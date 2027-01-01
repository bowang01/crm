# 0024 Landing page and demo business

- Date: 2027-01-01
- Status: Proposed
- Changes: nothing earlier; the signed-out start page was the sign-in page

## Context

- A visitor of crm.bowang.tech saw only the sign-in page: nothing said what the CRM does, and there was no way to look inside without an account
- The product is a multi-tenant CRM for businesses that quote for a job, win it and then do the work. The page should say that without naming one trade, so it can narrow later
- A demo must never reach a real person: visitors type in their own email addresses and phone numbers, and the CRM sends email, SMS and campaigns. It must not let one visitor lock out the next (deactivating the demo members, stripping a role), and it must not become free file hosting
- An empty demo shows nothing; its data must look like a business at work on any day, and be clean again after a day of visitors

## Decision

### Landing page

- "/" without a session shows the landing page (apps/web src/landing); every other page without a session still goes to the sign-in page, so links from emails keep working. Signing out ends on the landing page
- There is no sign-up: a business asks for its own account by email to support@bowang.tech (one constant in apps/web src/shared/contact). The landing page ends with that offer and has the address in its footer, the sign-in page says so under the form, and the user menu of the demo business has "Get your own account"
- Content: product name with sign-in and demo buttons; hero "From enquiry to invoice, in one place." with "The CRM for New Zealand businesses that quote, win and deliver jobs."; the flow Enquiry → Lead → Quote → Won → Project → Invoice; eight feature cards; a New Zealand section (GST, Privacy Act 2020, local formats); the demo section; all texts through i18n
- The page has no banner or other sign of the demo once inside

### The demo business

- One tenant marked `tenants.demo` (V42; a partial unique index allows only one), named "Fernwork Demo Builders": the product's own name, so it cannot be taken for a real company. Its members are invented, with addresses under demo.example.com (reserved for examples, never delivered) and no password, so nobody signs in as them from the sign-in page
- Visitors enter as one of three members, one per default role: Aroha Bennett (Admin, no team), James Whitfield (Manager, team Hamilton), Priya Nair (Sales rep, team Hamilton). Seeing the three roles side by side shows the access scope
- `crm.demo.enabled` (CRM_DEMO_ENABLED, default false; true in both compose files) turns it on. At start, tenancy.demo.DemoBusinessBootstrap makes the business when it is missing or empty
- GET /api/v1/auth/demo says whether the demo is on; POST /api/v1/auth/demo {role: ADMIN | MANAGER | SALES_REP} signs in as that member and enters the business in one step, like a sign-in with one membership (the earlier session ends, the LOGIN audit entry is written). No session needed; NOT_FOUND when the demo is off; at most 10 entries a minute per address (PublicPageRateLimiter)
- All visitors share the one business: what one changes, the next sees until the nightly reset. A sandbox per visitor was considered and left for later: it costs a new tenant per click, a clean-up job and a cap against abuse. Both use the same data maker and purge, so the switch stays open

### What the demo business refuses or does not send

- tenancy.auth.DemoRestrictionFilter runs after SessionMemberFilter and answers DEMO_RESTRICTED (403) when the bound tenant is the demo and the request is one of DemoRestrictions: uploads (files on records, email attachments, signature pictures), the CSV import, every integration write (calendar, Xero, Meta), the business mailbox, member, invitation, role and team changes, and the privacy purge. Reading is always allowed; all other work (customers, leads, quotes, projects, settings) stays open, because the data is made again every night
- Sending: messaging.message.SendMessageJob and campaigns.campaign.CampaignEmail ask tenancy.spi.DemoTenantService with the tenant id the job carries. For the demo they mark the message or recipient sent with a "demo-" provider id and hand nothing to Postmark, Twilio or the business mailbox. A campaign in the demo needs no broadcast provider
- DemoTenantService reads tenants.demo with plain SQL (a platform table without tenant_id) and keeps the answer in memory: the flag never changes after a tenant is made
- The frontend hides the upload buttons and disables the import file field when the session says `currentTenant.demo`; other refused actions show the DEMO_RESTRICTED text
- A password reset for a demo address creates a link that is sent to demo.example.com, which delivers nothing; no extra rule

### Invented records and the reset (part 2)

- `tenancy.demo.DemoBusinessService.reset()` makes the business again in one transaction of the tenant, so visitors never see it half made: DemoTenantPurge deletes its rows, provisioning gives it its roles, settings and stages again (TenantProvisioningService.provisionAgain), six members come back (Admin; Manager and two sales reps in team Hamilton; Manager and a sales rep in team Auckland), then every `tenancy.spi.DemoDataListener` writes its records as the Admin. A reset that is already running is not started twice
- The purge is a reviewed exception to soft delete: one statement of data-modifying CTEs, one per table with a tenant_id column (read from the catalog, so new tables are included). The foreign keys are checked when the statement ends, so the order and the cycles between tables (roles and memberships point at each other) do not matter. It locks the tenant row and refuses any tenant that is not the demo. The tenant row and the users stay, so the sessions stay valid: the members come back with the same user ids
- Each module writes its own records through its own services, so numbering, GST, stage history, winning and the access scope apply as for a member: settings (company details, with invented phone, address and a GST number above the real range), sales (40 customers, 48 leads at every stage, 31 quotes, 12 won projects, some in progress or completed), activities (calls, notes, site visits from two days ago to next week, tasks overdue, due today and coming up), pool (five website enquiries to claim), invoicing (six invoices made in the CRM: paid, overdue, part paid, a draft and new ones) and the inbox (eight conversations: customers writing about open leads and projects, linked to them with the business's answers, and new mail in the shared inbox nobody has linked; some read, some not). The inbox writes its mail in the reset's transaction and stores the answers as mail written in the business mailbox, so each is dated between the mails it answers. `DemoData` carries the day, the time zone, a random source with a fixed seed and the ids made so far; `DemoData.as(member, work)` runs work as another member, for records owned by whoever makes them (meetings, activities)
- Dates are relative to the day of the reset, so the home page always has work due. Records are created at the moment of the reset: their created time, stage history and quote issue day are that day
- When: every night at 3:00 Pacific/Auckland (DemoResetJob, JobRunr recurring job "demo-reset"), at start when the business is missing or empty, and when the demo's Admin chooses "Reset demo data" in the user menu (POST /api/v1/demo/reset; FORBIDDEN for other roles, NOT_FOUND elsewhere, CONFLICT while a reset runs)
- The business name comes back too, in case a visitor changed it (TenantProvisioningService.provisionAgain, which refuses any tenant but the demo). The purge also deletes the demo's audit log, whose rows are otherwise never deleted: it holds the visitors' sign-ins and addresses, which need not be kept
- Not made yet: campaigns, checklists and reviews

## Consequences

- The demo members' emails are under demo.example.com (tenancy.user.DemoAccounts). Anybody may sign in as them, so no business may invite them or be opened with one as its first Admin (CONFLICT), and no password reset is sent to them
- The demo keeps no files: besides uploads, the customer's signature on a checklist (a picture) is refused, and mail to the demo's inbox addresses is not accepted (InboundAddressLookup finds no demo business), so the purge leaves no files behind on disk
- A new endpoint that uploads, connects an outside service or changes members must be added to DemoRestrictions, or the demo allows it. Sending is covered wherever it goes through SendMessageJob or CampaignEmail
- A business rule that changes may break a demo listener; the reset then fails and logs it, and the demo keeps the data of the last good reset. A failure at start is logged too and does not stop the CRM. A new table needs nothing for the purge. A new module shows in the demo only when it adds a DemoDataListener
- The demo listeners must not start a new transaction (TenantTransactionRunner) inside the reset: it would not see the uncommitted rows
- Switching the demo off (CRM_DEMO_ENABLED=false) hides the section and refuses the entry; the business stays in the database
- The platform area lists the demo business like any other
