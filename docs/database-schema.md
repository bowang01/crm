# Database schema

Status: the phase 1 tables are created by apps/api/src/main/resources/db/migration/V1__create_phase_1_tables.sql (V3 makes setting names unique with case ignored); the model is explained in docs/adr/0002-domain-model.md. Change this file first, then the entities and a migration (docs/db-migration.md); business rules stay in docs/domain-model.md.

## Table list

| #   | Table                     | Purpose                                                | Group    | Phase |
| --- | ------------------------- | ------------------------------------------------------ | -------- | ----- |
| 1   | tenants                   | Customer businesses                                    | Platform | 1     |
| 2   | users                     | Sign-in accounts, shared by all tenants                | Platform | 1     |
| 3   | user_logins               | Microsoft and Google sign-in links                     | Platform | 1     |
| 4   | user_tokens               | One-time links: account set-up (later email, password) | Platform | 1     |
| 5   | audit_logs                | Security-relevant actions                              | Platform | 1     |
| 6   | tenant_settings           | Company profile, GST, numbering, lifecycle choices     | Shared   | 1     |
| 7   | roles                     | Roles of a tenant and what they may do                 | Shared   | 1     |
| 8   | tenant_memberships        | Which user belongs to which tenant, with role and team | Shared   | 1     |
| 9   | teams                     | Teams                                                  | Shared   | 1     |
| 10  | user_invitations          | Not built: invitations are INVITED memberships         | Shared   | 1     |
| 11  | lifecycle_stages          | Lead stages, project statuses, customer statuses       | Shared   | 1     |
| 12  | lead_sources              | Where customers and leads come from                    | Shared   | 1     |
| 13  | enquiry_types             | What customers ask for                                 | Shared   | 1     |
| 14  | services                  | Price list                                             | Shared   | 1     |
| 15  | quote_packages            | Standard quotes                                        | Shared   | 1     |
| 16  | quote_package_lines       | Services in a standard quote                           | Child    | 1     |
| 17  | customers                 | Everybody the business knows                           | Owned    | 1     |
| 18  | leads                     | Enquiries for a job, from first contact to won or lost | Owned    | 1     |
| 19  | lead_stage_history        | Every stage change of a lead                           | Child    | 1     |
| 20  | projects                  | Work for a customer                                    | Owned    | 1     |
| 21  | quotes                    | Quote header                                           | Owned    | 1     |
| 22  | quote_lines               | Quote lines                                            | Child    | 1     |
| 23  | activities                | Calls, visits, emails, SMS, notes                      | Owned    | 1     |
| 24  | tasks                     | To-dos with due dates and reminders                    | Owned    | 1     |
| 25  | meetings                  | Site visits, Teams meetings, phone calls               | Owned    | 1     |
| 26  | attachments               | Metadata of uploaded files and photos                  | Owned    | 1     |
| 27  | notifications             | In-app messages for one user                           | Shared   | 1     |
| 28  | privacy_requests          | Access, correction and purge requests                  | Shared   | 1     |
| 29  | import_jobs               | CSV imports and their results                          | Shared   | 1     |
| 30  | pool_enquiries            | Website and platform enquiries nobody has taken yet    | Shared   | 2     |
| 31  | message_templates         | Email and SMS templates                                | Shared   | 2     |
| 32  | sent_messages             | Emails and SMS sent from a record, with delivery state | Owned    | 2     |
| 33  | inbox_messages            | Mail received at the business's inbox address          | Shared   | 2     |
| 34  | marketing_consent_changes | History of marketing consent of customers              | Child    | 2     |
| 35  | segments                  | Saved rules that pick customers                        | Shared   | 2     |
| 36  | campaigns                 | Marketing emails to a segment, once or repeating       | Owned    | 2     |
| 37  | campaign_recipients       | One email of one campaign send and its delivery        | Child    | 2     |
| 38  | calendar_connections      | A member's Outlook or Google Calendar connection       | Shared   | 2     |
| 39  | xero_connections          | A business's Xero organisation connection              | Shared   | 2     |
| 40  | xero_contacts             | Which Xero contact stands for which customer           | Child    | 2     |
| 41  | invoices                  | Invoices made from a project, in Xero or in the CRM    | Owned    | 2     |
| 41a | invoice_payments          | Payments on invoices made in the CRM                   | Child    | 2     |
| 42  | reviews                   | A customer's review of a finished project              | Owned    | 2     |
| 43  | project_checklists        | The checklist of a project and its sign-off            | Child    | 2     |
| 44  | project_checklist_items   | Items of a project checklist                           | Child    | 2     |
| 45  | conversations             | One email exchange with one outside address            | Owned    | 2     |
| 46  | meta_pages                | Facebook Pages a business connected for lead ads       | Shared   | 2     |
| 47  | platform_audit_logs       | What platform admins did (ADR 0017)                    | Platform | 2     |
| 48  | mailbox_connections       | The business mailbox, over IMAP and SMTP (ADR 0018)    | Shared   | 2     |
| 49  | message_attachments       | Files uploaded for and sent with an email (ADR 0018)   | Owned    | 2     |
| 50  | email_signatures          | A member's email signature (ADR 0018)                  | Shared   | 2     |
| 51  | signature_images          | Pictures of a member's email signature (ADR 0018)      | Shared   | 2     |
| 52  | inbox_attachments         | Files kept from received mail (ADR 0019)               | Child    | 2     |

- Phase 2, not designed in detail yet: billing (Stripe), custom fields, two-factor sign-in.
- Spring Session and JobRunr bring their own tables. They go in separate `session` and `jobs` schemas and are not described here.

## Common columns

"Business tables" are the Owned, Shared and Child groups.

| Column        | Type                  | Owned | Shared | Child | Notes                                                                                   |
| ------------- | --------------------- | ----- | ------ | ----- | --------------------------------------------------------------------------------------- |
| id            | uuid                  | yes   | yes    | yes   | Primary key, UUIDv7 generated by the application                                        |
| tenant_id     | uuid, not null        | yes   | yes    | yes   | FK to tenants                                                                           |
| created_at    | timestamptz, not null | yes   | yes    | yes   | UTC                                                                                     |
| updated_at    | timestamptz, not null | yes   | yes    | yes   | UTC                                                                                     |
| deleted_at    | timestamptz, null     | yes   | yes    | yes   | Null means not deleted                                                                  |
| created_by_id | uuid, null            | yes   | yes    | yes   | The user who created the row; null when created by a background job                     |
| version       | integer, not null     | yes   | yes    | yes   | Increased on every change (JPA @Version)                                                |
| owner_id      | uuid, not null        | yes   | no     | no    | The responsible user; drives access scope. Null only on customers that are Enquiry only |
| team_id       | uuid, null            | yes   | no     | no    | The owner's team in this tenant; null when the owner has no team                        |

- Shared tables have no owner; role switches decide who can change them. Notifications are visible only to their recipient.
- Child tables have no owner; access follows the parent record.
- Rows that belong to a customer, lead or project (quotes, activities, tasks, meetings, attachments) are visible to their owner and to whoever may open their lead or project, or their customer when they have neither (docs/domain-model.md).
- The tables below list only the columns that come on top of the common ones.

## Conventions

- Names: snake_case, plural tables.
- Fixed enums: stored as varchar(30) text in upper case, exactly like the Java constants (@Enumerated(EnumType.STRING)), e.g. DISQUALIFIED. Allowed values live only in the Java enums, so there are no CHECK constraints repeating them. The column comments list them.
- Values a tenant sets up (stages, roles, sources, enquiry types) are rows referenced by id, never enums.
- Money: numeric(18,2) (BigDecimal), always excluding GST unless the column says otherwise. The currency is the tenant's (tenants.currency); a currency column is added when several currencies are needed.
- Emails: stored as typed, compared with lower(email). The indexes on email use lower(email) too.
- Phones: stored as typed; matching compares digits only.
- Soft delete: a query filter hides rows with deleted_at set. Rows are physically deleted only by the privacy purge.
- Unique indexes on business tables start with tenant_id and carry `WHERE deleted_at IS NULL`, so a deleted value can be used again.
- Tenant-safe foreign keys: each referenced business table has a unique constraint on (tenant_id, id), and foreign keys between business tables use (tenant_id, xxx_id). The database itself then rejects a link to another tenant's record.
- User references in business tables (owner_id, created_by_id, user_id, handled_by_id) use (tenant_id, xxx_id) to tenant_memberships (tenant_id, user_id), so a record can only point to a member of the same tenant. tenant_memberships itself references users.
- Foreign keys use ON DELETE RESTRICT. The purge removes or unlinks dependent rows explicitly.
- Concurrency: JPA checks the version column on every update. Bulk updates in SQL must increase it themselves.
- Every foreign key has an index.

## Platform tables

These do not follow the common columns; all their columns are listed.

### tenants

| Column                 | Type         | Null | Notes                                                                                  |
| ---------------------- | ------------ | ---- | -------------------------------------------------------------------------------------- |
| id                     | uuid         | no   | Primary key                                                                            |
| name                   | varchar(200) | no   | Shown in the app and when switching business                                           |
| plan                   | varchar(30)  | no   |                                                                                        |
| status                 | varchar(30)  | no   | TRIAL, ACTIVE, SUSPENDED                                                               |
| time_zone              | varchar(60)  | no   | Default Pacific/Auckland                                                               |
| currency               | varchar(3)   | no   | Default NZD                                                                            |
| locale                 | varchar(10)  | no   | Default en-NZ                                                                          |
| demo                   | boolean      | no   | The public demo business (docs/adr/0024); default false, at most one (ux_tenants_demo) |
| created_at, updated_at | timestamptz  | no   |                                                                                        |
| deleted_at             | timestamptz  | yes  |                                                                                        |
| version                | integer      | no   |                                                                                        |

Creating a tenant also creates its tenant_settings row, the roles Sales rep, Manager and Admin, and the default lifecycle stages.

### users

One row per person. The same account can join several tenants, so nothing tenant-specific is stored here.

| Column                 | Type         | Null | Notes                                                                             |
| ---------------------- | ------------ | ---- | --------------------------------------------------------------------------------- |
| id                     | uuid         | no   | Primary key                                                                       |
| email                  | varchar(256) | no   |                                                                                   |
| email_confirmed        | boolean      | no   | Default false                                                                     |
| password_hash          | text         | yes  | Null when only Microsoft or Google sign-in is used                                |
| access_failed_count    | integer      | no   | Failed sign-ins since the last successful one                                     |
| lockout_end            | timestamptz  | yes  | Sign-in is refused until then                                                     |
| display_name           | varchar(200) | no   |                                                                                   |
| is_active              | boolean      | no   | False blocks sign-in to every tenant                                              |
| last_login_at          | timestamptz  | yes  |                                                                                   |
| platform_admin         | boolean      | no   | Default false. Opens and suspends businesses (ADR 0017); not a role of any tenant |
| created_at, updated_at | timestamptz  | no   |                                                                                   |
| deleted_at             | timestamptz  | yes  |                                                                                   |
| version                | integer      | no   |                                                                                   |

- Unique: lower(email), across all tenants.
- Roles are stored on tenant_memberships.

### user_logins and user_tokens

They have no tenant_id and are only reached through users.

user_logins: one row per linked Microsoft or Google account.

| Column     | Type         | Null | Notes                           |
| ---------- | ------------ | ---- | ------------------------------- |
| id         | uuid         | no   | Primary key                     |
| user_id    | uuid         | no   | FK to users                     |
| provider   | varchar(30)  | no   | MICROSOFT, GOOGLE               |
| subject    | varchar(256) | no   | The provider's id of the person |
| created_at | timestamptz  | no   |                                 |

Unique: (provider, subject). Index: (user_id).

user_tokens: one row per one-time link for a user.

| Column     | Type         | Null | Notes                                                                                                                                                                                                   |
| ---------- | ------------ | ---- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| id         | uuid         | no   | Primary key                                                                                                                                                                                             |
| user_id    | uuid         | no   | FK to users                                                                                                                                                                                             |
| purpose    | varchar(30)  | no   | ACCOUNT_SETUP (first password of a new business admin or an invited member, 7 days, ADR 0017 and 0022); RESET_PASSWORD (a new password for a forgotten one, 1 hour, ADR 0023); CONFIRM_EMAIL is planned |
| token_hash | varchar(128) | no   | Unique; SHA-256 of the token, hex. The raw token is never stored                                                                                                                                        |
| expires_at | timestamptz  | no   |                                                                                                                                                                                                         |
| used_at    | timestamptz  | yes  | Also set when a newer link of the same purpose replaces it                                                                                                                                              |
| created_at | timestamptz  | no   |                                                                                                                                                                                                         |

Index: (user_id).

### platform_audit_logs

What platform admins did (ADR 0017). No tenant_id: it belongs to no tenant. Append-only: rows are never updated or deleted.

| Column             | Type        | Null | Notes                                                                                                                                       |
| ------------------ | ----------- | ---- | ------------------------------------------------------------------------------------------------------------------------------------------- |
| id                 | uuid        | no   | Primary key                                                                                                                                 |
| user_id            | uuid        | yes  | FK to users. Who did it; for PLATFORM_ADMIN_CREATED the admin made at start, for ACCOUNT_SET_UP the new admin                               |
| action             | varchar(60) | no   | PLATFORM_ADMIN_CREATED, PLATFORM_LOGIN, TENANT_OPENED, TENANT_STATUS_CHANGED, SETUP_LINK_CREATED, ACCOUNT_SET_UP, PASSWORD_RESET (ADR 0023) |
| affected_tenant_id | uuid        | yes  | FK to tenants: the business it was about                                                                                                    |
| affected_user_id   | uuid        | yes  | FK to users: the admin a set-up link is for                                                                                                 |
| new_status         | varchar(20) | yes  | For TENANT_STATUS_CHANGED: the status the business moved to (TRIAL, ACTIVE, SUSPENDED)                                                      |
| ip_address         | inet        | yes  |                                                                                                                                             |
| occurred_at        | timestamptz | no   |                                                                                                                                             |

Indexes: (occurred_at desc), (affected_tenant_id), (user_id).

### audit_logs

Append-only: rows are never updated or soft-deleted.

| Column      | Type        | Null | Notes                                                                                                                                                                                                                            |
| ----------- | ----------- | ---- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| id          | uuid        | no   | Primary key                                                                                                                                                                                                                      |
| tenant_id   | uuid        | no   | FK to tenants                                                                                                                                                                                                                    |
| user_id     | uuid        | yes  | Null for background jobs                                                                                                                                                                                                         |
| action      | varchar(60) | no   | LOGIN (written when the user enters a tenant), EXPORT, DELETE, PERMISSION_CHANGE (role rules, a member's role, deactivating), PURGE, STAGE_CORRECTION, CORRECTION (a person corrected by a privacy request), IMPORT (CSV import) |
| entity_type | varchar(30) | yes  |                                                                                                                                                                                                                                  |
| entity_id   | uuid        | yes  | No foreign key, so the entry survives a purge                                                                                                                                                                                    |
| details     | jsonb       | yes  | Names of changed fields, never personal values                                                                                                                                                                                   |
| ip_address  | inet        | yes  | Stored for sign-ins                                                                                                                                                                                                              |
| occurred_at | timestamptz | no   |                                                                                                                                                                                                                                  |

Index: (tenant_id, occurred_at desc).

## Tenancy tables

### tenant_settings

One row per tenant. Shown on quotes and invoices; no personal information.

| Column                  | Type         | Null | Notes                                                                                                                                                          |
| ----------------------- | ------------ | ---- | -------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| legal_name              | varchar(200) | yes  |                                                                                                                                                                |
| nzbn                    | varchar(13)  | yes  | New Zealand Business Number                                                                                                                                    |
| gst_registered          | boolean      | no   | Default true. False means no GST on quotes                                                                                                                     |
| gst_number              | varchar(20)  | yes  |                                                                                                                                                                |
| address                 | varchar(500) | yes  |                                                                                                                                                                |
| phone                   | varchar(30)  | yes  |                                                                                                                                                                |
| email                   | varchar(256) | yes  |                                                                                                                                                                |
| website                 | varchar(300) | yes  |                                                                                                                                                                |
| bank_account            | varchar(30)  | yes  | Shown on invoices                                                                                                                                              |
| quote_prefix            | varchar(10)  | no   | e.g. Q-                                                                                                                                                        |
| next_quote_number       | integer      | no   | Taken and increased in the same transaction as the quote, with the row locked. May be set lower than a number in use: taking a number skips the numbers in use |
| quote_valid_days        | integer      | no   | Default 30                                                                                                                                                     |
| quote_terms             | text         | yes  |                                                                                                                                                                |
| invoice_prefix          | varchar(10)  | no   | For invoices made in the CRM                                                                                                                                   |
| next_invoice_number     | integer      | no   |                                                                                                                                                                |
| payment_days            | integer      | no   | Default 20                                                                                                                                                     |
| invoice_note            | text         | yes  |                                                                                                                                                                |
| new_customer_stage_id   | uuid         | no   | FK to lifecycle_stages (CUSTOMER): status of a new customer                                                                                                    |
| won_customer_stage_id   | uuid         | no   | FK to lifecycle_stages (CUSTOMER): status after a won lead                                                                                                     |
| show_returned_label     | boolean      | no   | Default true                                                                                                                                                   |
| show_resurrected_label  | boolean      | no   | Default true                                                                                                                                                   |
| review_auto_request     | boolean      | no   | Default false. Ask the customer for a review when a project first becomes Completed (ADR 0010, V14)                                                            |
| default_checklist_items | jsonb        | no   | Default `[]`. Up to 30 texts of 200 characters copied into a project's checklist when it is made (ADR 0010, V15). The migration fills the five default items   |

Unique: (tenant_id).

### roles

| Column          | Type          | Null | Notes                                                                                                                                                                                                                           |
| --------------- | ------------- | ---- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| name            | varchar(100)  | no   | Unique per tenant                                                                                                                                                                                                               |
| is_admin        | boolean       | no   | The fixed Admin role: can do everything, cannot be changed or deleted. One per tenant                                                                                                                                           |
| scope           | varchar(30)   | no   | OWN, TEAM, ALL: which leads, projects and customers members see and edit                                                                                                                                                        |
| create_scope    | varchar(30)   | no   | OWN, TEAM, ALL: for whom they may create leads                                                                                                                                                                                  |
| hand_over_scope | varchar(30)   | no   | NONE, TEAM, ALL: to whom they may hand over work                                                                                                                                                                                |
| permissions     | varchar(40)[] | no   | The feature blocks members may use (V39): USE_POOL, USE_INBOX, USE_CAMPAIGNS, CORRECT_STAGE, DELETE_RECORDS, MANAGE_SETTINGS, MANAGE_MEMBERS, CREATE_INVOICES, RECORD_PAYMENTS. Empty for Admin, which may do everything anyway |

- Unique: (tenant_id) where is_admin; (tenant_id, lower(name)), names are unique per tenant with case ignored (V39).
- A role used by a membership or invitation cannot be deleted.
- V39 replaced the nine boolean columns can_use_pool, can_use_campaigns, can_correct_stage, can_delete, can_manage_settings, can_manage_members, can_use_inbox, can_create_invoices and can_record_payments with permissions; a new feature block is one more value and a backfill, not a column.

### tenant_memberships

| Column           | Type        | Null | Notes                                  |
| ---------------- | ----------- | ---- | -------------------------------------- |
| user_id          | uuid        | no   | FK to users                            |
| role_id          | uuid        | no   | FK to roles                            |
| team_id          | uuid        | yes  | FK to teams; one team per tenant       |
| status           | varchar(30) | no   | INVITED, ACTIVE, INACTIVE (ADR 0022)   |
| last_accessed_at | timestamptz | yes  | Last time the user entered this tenant |

- Unique: (tenant_id, user_id), including deleted rows, because other tables reference it. A person who rejoins gets the old row back.
- INVITED: an invitation not yet accepted (docs/adr/0022-member-invitations.md). It is offered at sign-in and becomes ACTIVE the first time the user enters the tenant; it is left out wherever members are chosen. Cancelling it soft-deletes the row; inviting the person again brings the row back.
- After sign-in the user picks a tenant (skipped when there is only one). The server checks for an active or invited membership and stores the tenant in the session.
- Listing a user's own memberships before a tenant is chosen is the one reviewed exception to the tenant filter.
- When team_id changes, team_id on every record the user owns in that tenant changes in the same transaction (ADR 0023); invoices, reviews and sent_messages keep the team of their time.
- INACTIVE: deactivated (ADR 0023). Their open work moved to a successor; reactivating sets ACTIVE again with the same role and team.
- Indexes: (user_id), (tenant_id, role_id), (tenant_id, team_id).

### teams

| Column | Type         | Null | Notes                                 |
| ------ | ------------ | ---- | ------------------------------------- |
| name   | varchar(100) | no   | Unique per tenant, case ignored (V41) |

The managers of a team are its active members whose role has scope TEAM. A team with memberships (invited and deactivated included) cannot be deleted (ADR 0023).

### user_invitations

Not built. An invitation is a tenant_memberships row with status INVITED, and its link is a user_tokens row (docs/adr/0022-member-invitations.md).

### lifecycle_stages

| Column      | Type         | Null | Notes                                                                                                               |
| ----------- | ------------ | ---- | ------------------------------------------------------------------------------------------------------------------- |
| kind        | varchar(30)  | no   | LEAD, PROJECT, CUSTOMER                                                                                             |
| name        | varchar(100) | no   | Unique per tenant and kind, case ignored                                                                            |
| color       | varchar(20)  | no   | A colour name of the theme, e.g. blue                                                                               |
| position    | integer      | no   | Order within the kind; open lead stages are followed in this order                                                  |
| outcome     | varchar(30)  | yes  | Null for an open stage. Fixed outcomes: WON, LOST, DISQUALIFIED (LEAD), COMPLETED (PROJECT). They cannot be deleted |
| needs_quote | boolean      | no   | LEAD only: a lead reaches this stage only with a quote                                                              |

- Unique: (tenant_id, kind, outcome) where outcome is not null.
- Fixed outcomes always come after the open stages; only their colour can change.
- A stage used by a lead, project, customer or tenant_settings cannot be deleted.
- Defaults for a new tenant: LEAD New, Contacted, Quoted (needs a quote), Negotiation, Won, Lost, Disqualified; PROJECT Planned, In progress, On hold, Completed; CUSTOMER Prospect, Active, Past.

### lead_sources

| Column         | Type         | Null | Notes                                                                                    |
| -------------- | ------------ | ---- | ---------------------------------------------------------------------------------------- |
| name           | varchar(100) | no   | Unique per tenant, case ignored                                                          |
| kind           | varchar(30)  | no   | MANUAL, WEBSITE, PLATFORM. The last two feed the pool through their intake_key (phase 2) |
| intake_key     | varchar(64)  | yes  | Key in the intake address; null for MANUAL. Unique across tenants. See pool_enquiries    |
| is_third_party | boolean      | no   | Collected by somebody else, so a privacy notice is needed (IPP3A)                        |
| is_active      | boolean      | no   | Default true. A hidden source stays on old records but cannot be chosen                  |

- A source used by a customer or lead cannot be deleted, only hidden. Its kind cannot change after creation; a PLATFORM source is always third party.
- Defaults for a new tenant: Website (WEBSITE); Google Ads, Facebook, Instagram (PLATFORM, so third party); Referral (MANUAL, third party); Phone enquiry, Email, Event, Other (MANUAL).

### enquiry_types

| Column    | Type         | Null | Notes                           |
| --------- | ------------ | ---- | ------------------------------- |
| name      | varchar(100) | no   | Unique per tenant, case ignored |
| is_active | boolean      | no   | Default true                    |

- An enquiry type in use cannot be deleted, only hidden.
- Defaults for a new tenant: Installation, Maintenance, Repair, Quote request, Other.

### services

| Column     | Type          | Null | Notes                           |
| ---------- | ------------- | ---- | ------------------------------- |
| name       | varchar(200)  | no   | Unique per tenant, case ignored |
| unit       | varchar(30)   | yes  | e.g. hour, m²                   |
| unit_price | numeric(18,2) | no   | Excluding GST                   |
| is_active  | boolean       | no   | Default true                    |

- A service used by a line of a standard quote or a quote cannot be deleted, only hidden. A new tenant has no services.

### quote_packages and quote_package_lines

quote_packages:

| Column | Type         | Null | Notes                           |
| ------ | ------------ | ---- | ------------------------------- |
| name   | varchar(200) | no   | Unique per tenant, case ignored |

quote_package_lines:

| Column     | Type          | Null | Notes                |
| ---------- | ------------- | ---- | -------------------- |
| package_id | uuid          | no   | FK to quote_packages |
| service_id | uuid          | no   | FK to services       |
| line_no    | integer       | no   |                      |
| quantity   | numeric(12,3) | no   |                      |

- Saving a standard quote replaces all its lines. A line may keep a hidden service the standard quote already had; new lines need a shown one.
- Nothing links to a standard quote (a quote copies its lines), so it can always be deleted.

## Customer and sales tables

### customers

Everybody the business knows. One row is one person.

| Column                       | Type         | Null | Notes                                                      |
| ---------------------------- | ------------ | ---- | ---------------------------------------------------------- |
| name                         | varchar(200) | no   | The person                                                 |
| company_name                 | varchar(200) | yes  |                                                            |
| job_title                    | varchar(100) | yes  |                                                            |
| phone                        | varchar(30)  | yes  |                                                            |
| email                        | varchar(256) | yes  |                                                            |
| address_line1, address_line2 | varchar(200) | yes  |                                                            |
| suburb, city                 | varchar(100) | yes  |                                                            |
| postcode                     | varchar(10)  | yes  |                                                            |
| country_code                 | varchar(2)   | no   | Default NZ                                                 |
| stage_id                     | uuid         | yes  | FK to lifecycle_stages (CUSTOMER). Null while Enquiry only |
| enquiry_type_id              | uuid         | yes  | FK to enquiry_types: what they asked about first           |
| source_id                    | uuid         | yes  | FK to lead_sources, when known. Cannot change once set     |
| source_detail                | varchar(300) | yes  | e.g. the name of the event or list                         |
| privacy_notice_status        | varchar(30)  | no   | NOT_REQUIRED, PENDING, NOTIFIED (IPP3A)                    |
| privacy_notified_at          | timestamptz  | yes  |                                                            |
| remark                       | text         | yes  |                                                            |

- owner_id and team_id are null while the customer is Enquiry only; owner_id and stage_id are both null or both set (CHECK).
- Unique: (tenant_id, lower(email)) where email is not null.
- Indexes: (tenant_id, name), (tenant_id, phone), (tenant_id, owner_id), (tenant_id, team_id), (tenant_id, stage_id).

### leads

| Column                | Type          | Null | Notes                                                   |
| --------------------- | ------------- | ---- | ------------------------------------------------------- |
| customer_id           | uuid          | no   | FK to customers. Stays when the customer is deleted     |
| name                  | varchar(200)  | no   | The job (project name)                                  |
| person_name           | varchar(200)  | no   | As given, also kept after the customer changes          |
| company_name          | varchar(200)  | yes  | As given                                                |
| job_title             | varchar(100)  | yes  | As given                                                |
| phone                 | varchar(30)   | yes  | As given                                                |
| email                 | varchar(256)  | yes  | As given                                                |
| stage_id              | uuid          | no   | FK to lifecycle_stages (LEAD)                           |
| enquiry_type_id       | uuid          | yes  | FK to enquiry_types                                     |
| description           | text          | yes  |                                                         |
| site_address          | varchar(500)  | yes  |                                                         |
| wanted_date           | date          | yes  | When the customer wants it done                         |
| amount                | numeric(18,2) | yes  | Quote total, excluding GST. Null until there is a quote |
| expected_close_date   | date          | yes  |                                                         |
| closed_at             | timestamptz   | yes  | Set when the stage is an outcome                        |
| closed_reason         | varchar(500)  | yes  | Required for LOST and DISQUALIFIED                      |
| source_id             | uuid          | yes  | FK to lead_sources, when known. Cannot change once set  |
| source_detail         | varchar(300)  | yes  |                                                         |
| privacy_notice_status | varchar(30)   | no   | NOT_REQUIRED, PENDING, NOTIFIED (IPP3A)                 |
| privacy_notified_at   | timestamptz   | yes  |                                                         |

- Indexes: (tenant_id, customer_id), (tenant_id, stage_id), (tenant_id, created_at), (tenant_id, closed_at), (tenant_id, lower(email)), (tenant_id, owner_id), (tenant_id, team_id).

### lead_stage_history

| Column        | Type          | Null | Notes                                                            |
| ------------- | ------------- | ---- | ---------------------------------------------------------------- |
| lead_id       | uuid          | no   | FK to leads                                                      |
| from_stage_id | uuid          | yes  | FK to lifecycle_stages. Null on creation                         |
| to_stage_id   | uuid          | no   | FK to lifecycle_stages                                           |
| amount        | numeric(18,2) | yes  | The lead's amount at that moment                                 |
| reason        | varchar(500)  | yes  | Why it was lost or disqualified; stays when the lead is reopened |
| is_correction | boolean       | no   | Default false                                                    |
| changed_at    | timestamptz   | no   |                                                                  |

The user who made the change is created_by_id. Index: (tenant_id, lead_id, changed_at).

### projects

| Column               | Type          | Null | Notes                                              |
| -------------------- | ------------- | ---- | -------------------------------------------------- |
| customer_id          | uuid          | no   | FK to customers                                    |
| lead_id              | uuid          | yes  | FK to leads; null for a project created on its own |
| name                 | varchar(200)  | no   |                                                    |
| stage_id             | uuid          | no   | FK to lifecycle_stages (PROJECT)                   |
| enquiry_type_id      | uuid          | yes  | FK to enquiry_types                                |
| description          | text          | yes  |                                                    |
| site_address         | varchar(500)  | yes  |                                                    |
| amount               | numeric(18,2) | yes  | The agreed amount, excluding GST                   |
| start_date, due_date | date          | yes  |                                                    |
| completed_at         | timestamptz   | yes  | Set when the stage is COMPLETED                    |

- Unique: (tenant_id, lead_id) where lead_id is not null.
- Indexes: (tenant_id, customer_id), (tenant_id, stage_id), (tenant_id, owner_id), (tenant_id, team_id), (tenant_id, completed_at).

### quotes

| Column                                        | Type          | Null | Notes                                                                                                                                        |
| --------------------------------------------- | ------------- | ---- | -------------------------------------------------------------------------------------------------------------------------------------------- |
| customer_id                                   | uuid          | no   | FK to customers                                                                                                                              |
| lead_id                                       | uuid          | yes  | FK to leads                                                                                                                                  |
| project_id                                    | uuid          | yes  | FK to projects                                                                                                                               |
| quote_number                                  | varchar(30)   | no   | Unique per tenant, including deleted rows                                                                                                    |
| title                                         | varchar(300)  | no   |                                                                                                                                              |
| status                                        | varchar(30)   | no   | SENT, ACCEPTED, DECLINED                                                                                                                     |
| issue_date, valid_until                       | date          | no   |                                                                                                                                              |
| gst_rate                                      | numeric(5,4)  | no   | 0.1500, or 0 when the tenant is not registered; stored so old quotes keep their rate                                                         |
| subtotal_excl_gst, gst_amount, total_incl_gst | numeric(18,2) | no   |                                                                                                                                              |
| note                                          | text          | yes  |                                                                                                                                              |
| answer_token                                  | varchar(43)   | no   | Random, base64url; the customer link. Unique across tenants, because it is looked up before a tenant is known (ADR 0010, V14). Never changes |
| answered_at                                   | timestamptz   | yes  | When the customer answered online; null when answered by hand or not at all                                                                  |
| answered_by_name                              | varchar(200)  | yes  | The name the customer typed when accepting; personal information                                                                             |
| answer_note                                   | varchar(1000) | yes  | The reason the customer gave when declining; personal information                                                                            |

- CHECK: lead_id or project_id is set.
- A status put back by hand clears answered_at, answered_by_name and answer_note.
- owner_id and team_id record who made the quote; access follows its lead or project, not the owner (docs/architecture.md, "Query filters").
- Indexes: (tenant_id, customer_id), (tenant_id, lead_id), (tenant_id, project_id), (tenant_id, owner_id).

### quote_lines

| Column      | Type          | Null | Notes                                     |
| ----------- | ------------- | ---- | ----------------------------------------- |
| quote_id    | uuid          | no   | FK to quotes                              |
| service_id  | uuid          | yes  | FK to services; null for a free-text line |
| line_no     | integer       | no   |                                           |
| description | varchar(500)  | no   | Copied from the service                   |
| quantity    | numeric(12,3) | no   |                                           |
| unit_price  | numeric(18,2) | no   | Excluding GST                             |
| line_total  | numeric(18,2) | no   | Excluding GST                             |

## Activity tables

activities, tasks, meetings and attachments share these link columns:

| Column      | Type | Null | Notes                                |
| ----------- | ---- | ---- | ------------------------------------ |
| customer_id | uuid | no   | FK to customers                      |
| lead_id     | uuid | yes  | FK to leads, of the same customer    |
| project_id  | uuid | yes  | FK to projects, of the same customer |

- Winning a lead fills project_id on the rows of the lead.
- Indexes: one per link column, starting with tenant_id; (tenant_id, owner_id).

### activities

| Column      | Type        | Null | Notes                                              |
| ----------- | ----------- | ---- | -------------------------------------------------- |
| type        | varchar(30) | no   | CALL, VISIT, EMAIL, SMS, NOTE                      |
| content     | text        | no   |                                                    |
| occurred_at | timestamptz | no   |                                                    |
| meeting_id  | uuid        | yes  | FK to meetings, when it is the result of a meeting |

Index: (tenant_id, customer_id, occurred_at desc), and the same for lead_id and project_id.

### tasks

| Column       | Type         | Null | Notes                                         |
| ------------ | ------------ | ---- | --------------------------------------------- |
| title        | varchar(300) | no   |                                               |
| description  | text         | yes  |                                               |
| due_at       | timestamptz  | yes  |                                               |
| status       | varchar(30)  | no   | OPEN, DONE                                    |
| completed_at | timestamptz  | yes  |                                               |
| remind_at    | timestamptz  | yes  |                                               |
| reminded_at  | timestamptz  | yes  | Set once sent, so a retry does not send twice |

- The assignee is owner_id; whoever assigned the task is created_by_id.
- Indexes: (tenant_id, owner_id, status, due_at), (tenant_id, team_id); (remind_at) where reminded_at is null.

### meetings

| Column              | Type         | Null | Notes                                                                                                                                                        |
| ------------------- | ------------ | ---- | ------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| type                | varchar(30)  | no   | SITE, TEAMS, MEET (Google Meet, V33), PHONE                                                                                                                  |
| title               | varchar(300) | no   |                                                                                                                                                              |
| starts_at           | timestamptz  | no   |                                                                                                                                                              |
| duration_minutes    | integer      | no   |                                                                                                                                                              |
| place               | varchar(500) | yes  |                                                                                                                                                              |
| attendees           | jsonb        | no   | Email addresses of invited people; default []                                                                                                                |
| note                | text         | yes  |                                                                                                                                                              |
| done_at             | timestamptz  | yes  | Set when the result is saved as an activity                                                                                                                  |
| calendar_event_id   | varchar(300) | yes  | Outlook or Google event (ADR 0009, ADR 0018)                                                                                                                 |
| join_url            | varchar(500) | yes  | Teams or Meet link (ADR 0009, ADR 0018)                                                                                                                      |
| calendar_user_id    | uuid         | yes  | Member whose calendar holds the event; FK (tenant_id, calendar_user_id) to tenant_memberships                                                                |
| calendar_provider   | varchar(30)  | yes  | MICROSOFT, GOOGLE: whose calendar holds the event; set exactly when calendar_event_id is (V33)                                                               |
| calendar_sync_state | varchar(30)  | no   | NONE, PENDING, SYNCING, SYNCED, FAILED; default NONE                                                                                                         |
| calendar_attempts   | integer      | no   | Failed tries of the current change; default 0                                                                                                                |
| calendar_error      | varchar(50)  | yes  | Error code of the last failed sync; never a message from Microsoft or Google                                                                                 |
| calendar_event_etag | varchar(200) | yes  | Google's etag of the event as the CRM last wrote or read it; a change read back with the same etag is the CRM's own (V36, ADR 0020)                          |
| calendar_written_at | timestamptz  | yes  | When the CRM last wrote the event; a change Google made before it is not applied (V37, ADR 0020)                                                             |
| calendar_claimed_at | timestamptz  | yes  | When a sync job took the meeting to write its event; empty when no write runs. No other job takes it meanwhile, unless older than 10 minutes (V38, ADR 0020) |

Indexes: (tenant_id, owner_id, starts_at), (tenant_id, team_id), (tenant_id, calendar_user_id), (tenant_id, calendar_user_id, calendar_event_id) where calendar_event_id is set (V37) and a partial index on calendar_sync_state = PENDING.

### attachments

| Column        | Type         | Null | Notes                                 |
| ------------- | ------------ | ---- | ------------------------------------- |
| file_name     | varchar(300) | no   |                                       |
| content_type  | varchar(100) | no   |                                       |
| size_bytes    | bigint       | no   |                                       |
| storage_key   | varchar(500) | no   | Files are stored outside the database |
| thumbnail_key | varchar(500) | yes  | Small copy of a photo                 |

## Pool tables (phase 2)

### pool_enquiries

An enquiry that arrived by itself (website form or platform) and has no customer yet. Shared group: no owner, because nobody has taken it; the role switch can_use_pool decides who sees it.

| Column                | Type         | Null | Notes                                                                    |
| --------------------- | ------------ | ---- | ------------------------------------------------------------------------ |
| source_id             | uuid         | no   | FK to lead_sources (kind WEBSITE or PLATFORM)                            |
| source_detail         | varchar(300) | yes  | e.g. the page or form that sent it                                       |
| enquiry_type_id       | uuid         | yes  | FK to enquiry_types; set when the sender named one of the tenant's types |
| name                  | varchar(200) | no   |                                                                          |
| company_name          | varchar(200) | yes  |                                                                          |
| phone                 | varchar(30)  | yes  |                                                                          |
| email                 | varchar(256) | yes  |                                                                          |
| message               | text         | yes  | At most 5000 characters                                                  |
| privacy_notice_status | varchar(30)  | no   | NOT_REQUIRED, PENDING (IPP3A): from the source when it arrived           |
| status                | varchar(30)  | no   | OPEN, TAKEN, DISCARDED. Default OPEN                                     |
| lead_id               | uuid         | yes  | FK to leads: the lead that took it. Set when status is TAKEN             |
| handled_at            | timestamptz  | yes  | When it was taken or discarded                                           |
| handled_by_id         | uuid         | yes  | The member who took or discarded it (tenant_memberships)                 |

- CHECK: email or phone is not null; lead_id is set exactly when status is TAKEN.
- created_at is the time it was received; created_by_id is null (nobody signed in).
- Indexes: (tenant_id, status, created_at desc), (tenant_id, lower(email)), (tenant_id, source_id), (tenant_id, enquiry_type_id), (tenant_id, lead_id).
- Deleting a source or enquiry type used by a pool enquiry is refused (foreign key and in-use check).
- The privacy purge deletes the rows of the person (same email or phone as the customer, or taken into one of its leads).

lead_sources.intake_key (varchar(64), null): random key of the intake address, set for kinds WEBSITE and PLATFORM and null for MANUAL. Unique across tenants (it is looked up before the tenant is known). It can only add enquiries to the pool of its source, so it is stored as it is and shown to members who change settings. Details: docs/adr/0006-pool-intake.md. A Google Ads lead form sends the same key in its body (docs/adr/0013-lead-ad-intake.md).

Lead ads (V18, docs/adr/0013-lead-ad-intake.md):

- pool_enquiries.external_id (varchar(100), null): the platform's id of the lead, `google:<lead_id>` or `meta:<leadgen_id>`; null for website forms and mail. Unique index (tenant_id, source_id, external_id) where it is set, deleted rows included, so a lead delivered again is not stored again, also after it was discarded

### meta_pages

Shared: a Facebook Page a business connected. Its Facebook lead ads go to the pool of source_id, its Instagram lead ads to the pool of instagram_source_id (V19).

| Column               | Type         | Null | Notes                                                                                |
| -------------------- | ------------ | ---- | ------------------------------------------------------------------------------------ |
| page_id              | varchar(40)  | no   | The Facebook Page id, as the webhook sends it                                        |
| page_name            | varchar(200) | no   | Shown in the settings                                                                |
| page_token_encrypted | text         | yes  | Page access token, AES-GCM (shared.crypto.TokenCipher). Null only after a disconnect |
| status               | varchar(30)  | no   | ACTIVE, NEEDS_RECONNECT                                                              |
| source_id            | uuid         | yes  | FK to lead_sources (kind PLATFORM) for the Facebook leads. Null: not taken in        |
| instagram_source_id  | uuid         | yes  | FK to lead_sources (kind PLATFORM) for the Instagram leads. Null: not taken in       |
| subscribed           | boolean      | no   | Whether the app was subscribed to the Page's leadgen events. Default false           |
| connected_at         | timestamptz  | no   |                                                                                      |
| connected_by_id      | uuid         | no   | FK (tenant_id, connected_by_id) to tenant_memberships                                |

- Unique: (tenant_id, page_id) where deleted_at is null. Index (page_id) where deleted_at is null, for the webhook's lookup across tenants (reviewed exception, docs/architecture.md); (tenant_id, source_id) and (tenant_id, instagram_source_id) where set.
- Disconnecting soft-deletes every row of the tenant and clears its token and sources.

## Marketing tables (phase 2)

Design: docs/adr/0008-campaigns-and-marketing-consent.md. roles.can_use_campaigns already exists. Also in this sprint:

- customers.email_consent and customers.sms_consent (varchar(30), null): SUBSCRIBED, UNSUBSCRIBED; null means not asked
- pool_enquiries.consent_email and pool_enquiries.consent_sms (boolean, not null, default false): what the website form sent
- tenant_settings keeps the company contact details used in the email footer.
- tenants.campaign_attempt_times (timestamptz array, not null) holds only the last 24 hours of send reservations as of the latest reservation. Person data purges leave these anonymous counters intact.

### marketing_consent_changes

Child of customers. Rows are only added.

| Column      | Type        | Null | Notes                                                  |
| ----------- | ----------- | ---- | ------------------------------------------------------ |
| customer_id | uuid        | no   | FK to customers                                        |
| channel     | varchar(30) | no   | EMAIL, SMS                                             |
| consent     | varchar(30) | no   | SUBSCRIBED, UNSUBSCRIBED                               |
| origin      | varchar(30) | no   | MEMBER, WEBSITE_FORM, UNSUBSCRIBE_LINK, SPAM_COMPLAINT |

Who and when are created_by_id (null without a member) and created_at.

- Index: (tenant_id, customer_id, created_at desc).

### segments

Shared group.

| Column | Type         | Null | Notes                      |
| ------ | ------------ | ---- | -------------------------- |
| name   | varchar(100) | no   |                            |
| rule   | jsonb        | no   | The conditions of the rule |

- Unique: (tenant_id, lower(name)) where deleted_at is null.

### campaigns

Owned.

| Column        | Type         | Null | Notes                                            |
| ------------- | ------------ | ---- | ------------------------------------------------ |
| name          | varchar(200) | no   |                                                  |
| segment_id    | uuid         | no   | FK to segments                                   |
| subject       | varchar(300) | yes  | Required to schedule                             |
| body          | text         | yes  | Required to schedule; at most 5000 characters    |
| status        | varchar(30)  | no   | DRAFT, SCHEDULED, PAUSED, SENT                   |
| repeat_every  | varchar(30)  | no   | ONCE, WEEKLY, MONTHLY                            |
| first_send_at | timestamptz  | yes  | The time the member chose; repeats count from it |
| next_send_at  | timestamptz  | yes  | Set while there is a send to come                |

- Indexes: (tenant_id, created_at desc), (tenant_id, segment_id), (next_send_at) where status is SCHEDULED.

### campaign_recipients

Child of campaigns: one email of one send.

| Column              | Type         | Null | Notes                                                                    |
| ------------------- | ------------ | ---- | ------------------------------------------------------------------------ |
| campaign_id         | uuid         | no   | FK to campaigns                                                          |
| customer_id         | uuid         | no   | FK to customers                                                          |
| send_at             | timestamptz  | no   | The scheduled time of this send                                          |
| anchor_at           | timestamptz  | yes  | The exact project completion or first contact the time condition matched |
| to_address          | varchar(256) | no   |                                                                          |
| status              | varchar(30)  | no   | QUEUED, SENDING, SENT, DELIVERED, FAILED, BOUNCED                        |
| error_code          | varchar(60)  | yes  |                                                                          |
| provider_message_id | varchar(100) | yes  |                                                                          |
| unsubscribe_token   | varchar(40)  | no   | Random, lowercase. Unique across tenants                                 |
| sent_at             | timestamptz  | yes  |                                                                          |
| attempted_at        | timestamptz  | yes  | When the attempt reserved a place in the rolling sending limit           |
| complained_at       | timestamptz  | yes  | When the first spam complaint was processed                              |

- Unique: (tenant_id, campaign_id, customer_id, send_at); (tenant_id, campaign_id, customer_id, anchor_at) when there is an anchor; (unsubscribe_token).
- Indexes: (tenant_id, customer_id), (provider_message_id) and a partial index for pending sends.
- The body is not copied per recipient.

## Messaging tables (phase 2)

Design: docs/adr/0007-email-sms-and-inbox.md. Also in this sprint:

- roles.can_use_inbox (boolean, not null, default false): may see and handle the inbox. The migration sets it to the value of can_use_pool for existing roles; new default roles get true
- tenant_settings.inbox_key (varchar(40), not null): the random part of the business's inbox address, lowercase letters and digits. Unique across tenants (it is looked up before the tenant is known). Existing tenants get a random key in the migration
- lead_sources.intake_mail_key (varchar(40), null): the same for the mail address of a source of kind PLATFORM; null for other kinds. Unique across tenants
- Neither key can read anything, so both are stored as they are and shown in the settings
- notifications.type gets REPLY_RECEIVED (comment only); its entity is the lead, project or customer the reply was filed on, so the UI links to that record

### message_templates

| Column  | Type         | Null | Notes                   |
| ------- | ------------ | ---- | ----------------------- |
| channel | varchar(30)  | no   | EMAIL, SMS              |
| name    | varchar(100) | no   |                         |
| subject | varchar(300) | yes  | Email only              |
| body    | text         | no   | At most 5000 characters |

- Unique: (tenant_id, channel, lower(name)) where deleted_at is null.
- V33 (ADR 0018): body_html (text, null): the cleaned HTML of an EMAIL template, at most 100,000 characters; null for SMS. CHECK: set exactly when channel is EMAIL. For EMAIL, body holds the plain text derived from it (at most 10,000 characters). The migration fills body_html of existing email templates from body, escaped, one paragraph per paragraph

### sent_messages

An email or SMS a member sent from a record. Owned: the owner is the member who sent it, and it follows its customer, lead or project for access, like activities.

Link columns: customer_id (not null), lead_id, project_id as for activities (see above).

| Column              | Type         | Null | Notes                                                                               |
| ------------------- | ------------ | ---- | ----------------------------------------------------------------------------------- |
| channel             | varchar(30)  | no   | EMAIL, SMS                                                                          |
| to_address          | varchar(256) | no   | Email address, or the phone number in international form                            |
| subject             | varchar(300) | yes  | Email only                                                                          |
| body                | text         | no   | As sent                                                                             |
| quote_id            | uuid         | yes  | FK to quotes: the quote whose PDF was attached                                      |
| invoice_id          | uuid         | yes  | FK to invoices: the invoice made in the CRM whose PDF was attached (V26)            |
| activity_id         | uuid         | no   | FK to activities: the EMAIL or SMS activity made when it was sent                   |
| status              | varchar(30)  | no   | QUEUED, SENT, DELIVERED, FAILED, BOUNCED. Default QUEUED                            |
| error_code          | varchar(60)  | yes  | Short code from the provider or the sender, never text of the message               |
| provider_message_id | varchar(100) | yes  | The provider's id; delivery news is matched by it                                   |
| reply_token         | varchar(40)  | yes  | Emails only: random, lowercase; part of the Reply-To address. Unique across tenants |
| sent_at             | timestamptz  | yes  | When the provider accepted it                                                       |
| delivered_at        | timestamptz  | yes  |                                                                                     |

- Indexes: (tenant_id, customer_id, created_at desc), lead_id and project_id the same; (tenant_id, status) where status is QUEUED; (provider_message_id); unique (reply_token) where not null; (tenant_id, created_at) for the daily SMS count.
- The privacy export, correction and purge go through the customer.
- V33 (ADR 0018): body_html (text, null): the cleaned HTML of an email, as sent; body keeps the plain text part. sent_via (varchar(30), not null, default PLATFORM): PLATFORM (Postmark, ADR 0007), MAILBOX (SMTP of the business mailbox; no reply token; BOUNCED from a bounce report, never DELIVERED)
- V34 (ADR 0019): customer_id and activity_id may be null, only together (check `ck_sent_messages_activity_with_customer`): a reply in a conversation that has no record yet, with conversation_id set and no lead or project (check `ck_sent_messages_unlinked_in_conversation`). Linking the conversation fills them. The privacy export and purge also find such replies by to_address

### inbox_messages

Mail that reached the business's inbox address. Shared group: no owner; the role switch can_use_inbox decides who sees it.

| Column              | Type         | Null | Notes                                                             |
| ------------------- | ------------ | ---- | ----------------------------------------------------------------- |
| from_email          | varchar(256) | no   | Lowercase is only used to compare; stored as received             |
| from_name           | varchar(200) | yes  |                                                                   |
| subject             | varchar(500) | yes  |                                                                   |
| body                | text         | no   | Plain text, at most 50,000 characters                             |
| attachment_names    | jsonb        | no   | Names of attachments that were not kept; default []               |
| body_html           | text         | yes  | V34: the cleaned HTML part, at most 500,000 characters (ADR 0019) |
| internet_message_id | varchar(300) | no   | The Message-ID header (or the provider's id); a repeat is dropped |
| received_at         | timestamptz  | no   | When it arrived                                                   |
| read_at             | timestamptz  | yes  | Shared by all who use the inbox                                   |
| reply_to_sent_id    | uuid         | yes  | FK to sent_messages: the message this one answers                 |
| customer_id         | uuid         | yes  | Set when the message is saved to a record (or filed as a reply)   |
| lead_id             | uuid         | yes  | As for activities                                                 |
| project_id          | uuid         | yes  | As for activities                                                 |
| activity_id         | uuid         | yes  | FK to activities: the EMAIL activity made from it                 |
| saved_at            | timestamptz  | yes  | Set exactly when activity_id is                                   |
| saved_by_id         | uuid         | yes  | The member who saved it; null when filed as a reply               |

- Unique: (tenant_id, internet_message_id) where deleted_at is null.
- Indexes: (tenant_id, received_at desc), (tenant_id, lower(from_email)), (tenant_id, read_at) where read_at is null, (tenant_id, reply_to_sent_id).
- The privacy purge deletes the messages whose sender email is the customer's email, and the messages filed on the customer's records.

### inbox_attachments

A file of received mail, kept with the checks of ADR 0005 (V34, ADR 0019). Child of inbox_messages: whoever may read the conversation may read its files.

| Column           | Type         | Null | Notes                                                                 |
| ---------------- | ------------ | ---- | --------------------------------------------------------------------- |
| inbox_message_id | uuid         | no   | FK (tenant_id, inbox_message_id) to inbox_messages                    |
| file_name        | varchar(300) | no   | As received, cleaned; never part of a path                            |
| content_type     | varchar(100) | no   | From the file's checked type                                          |
| size_bytes       | bigint       | no   | At most 20 MB; a mail's files together at most 25 MB, at most 20      |
| storage_key      | varchar(500) | no   | `FileStorage` key, `<tenant_id>/<random uuid>` (ADR 0005)             |
| content_id       | varchar(300) | yes  | The part's Content-ID, without <>; `cid:` pictures point at it        |
| inline           | boolean      | no   | A picture shown in the HTML; hidden from the file list. Default false |

- Index: (tenant_id, inbox_message_id).
- The privacy export lists the files of the person's mail; the purge deletes them with their content, before the messages.

## Conversation tables (phase 2)

Design: docs/adr/0011-conversations-mailboxes-and-pool-assignment.md. Sprint 16 part 1 (V16: conversations) and Sprint 16 part 2 (V17: pool assignment). The personal mailboxes planned for Sprint 17 (V18) were replaced by the business mailbox of ADR 0018 and are not built.

### conversations

One email exchange between the business and one outside address. Owned, but not through the access-scope filter alone: an unlinked one has no owner and is seen by members with the switch can_use_inbox; a linked one follows its record, like activities.

Link columns: customer_id, lead_id, project_id as for activities, all null until linked.

| Column          | Type         | Null | Notes                                                                               |
| --------------- | ------------ | ---- | ----------------------------------------------------------------------------------- |
| mailbox         | varchar(30)  | no   | SHARED (the CHECK of V16 also allows PERSONAL, which nothing writes since ADR 0018) |
| outside_email   | varchar(256) | no   | The customer's side; stored as received, compared in lowercase                      |
| outside_name    | varchar(200) | yes  |                                                                                     |
| subject         | varchar(500) | yes  | Of the first message                                                                |
| last_message_at | timestamptz  | no   | Time of the newest message, for the lists                                           |
| owner_id        | uuid         | yes  | Owner of the linked record (lead, else project, else customer); null while unlinked |
| team_id         | uuid         | yes  | As for other owned rows                                                             |
| linked_at       | timestamptz  | yes  | Set exactly when customer_id is                                                     |
| linked_by_id    | uuid         | yes  | The member who linked it; null for automatic assignment and filed replies           |

- CHECK: customer_id is null exactly when linked_at is null; lead_id and project_id need customer_id.
- Indexes (V16): (tenant_id, mailbox, last_message_at desc), (tenant_id, owner_id, last_message_at desc), (tenant_id, lower(outside_email)), and (tenant_id, x) for customer_id, lead_id, project_id, team_id, linked_by_id and created_by_id.
- Handing over or winning a record moves owner_id, team_id and the lead and project links, like tasks.
- The privacy purge deletes the conversations of the customer's records and those whose outside_email is the customer's email, after their messages.

New columns in Sprint 16 part 1 (V16):

- inbox_messages.conversation_id (uuid, null): FK to conversations. CHECK: set on every live row (deleted_at is not null or conversation_id is not null); the deleted marker rows that only remember a Message-ID have none. Index (tenant_id, conversation_id, received_at)
- inbox_messages.in_reply_to (varchar(300), null) and inbox_messages.reference_ids (jsonb, not null, default []): Message-IDs named by the mail, used only to find its conversation
- sent_messages.conversation_id (uuid, null): FK to conversations; set for every EMAIL, null for SMS. CHECK: channel EMAIL exactly when it is set. Index (tenant_id, conversation_id, created_at)
- sent_messages.internet_message_id (varchar(300), null): the Message-ID the CRM sent the email with. Index (tenant_id, internet_message_id) where it is set

The backfill gives each sent email a conversation linked to its record, puts a reply from the same address into the conversation of the sent message it answers, and gives every other live inbox message a SHARED conversation of its own, linked when the message was saved, with the owner of that record.

New columns in Sprint 16 part 2 (V17):

- pool_enquiries.conversation_id (uuid, null): FK to conversations, for platform mail; ON DELETE SET NULL (conversation_id), because the privacy purge may remove the conversation first. Index (tenant_id, conversation_id) where it is set
- lead_sources.assign_mode (varchar(30), not null, default MANUAL): MANUAL, AUTO. lead_sources.assign_to_user_id (uuid, null, FK (tenant_id, user_id) to tenant_memberships; set only for AUTO) and lead_sources.default_enquiry_type_id (uuid, null, FK to enquiry_types; optional for both modes, given to leads of enquiries that name no type). CHECK: AUTO needs the member and a kind of WEBSITE or PLATFORM. Indexes on both where set
- customers.source_id and leads.source_id become nullable (ADR 0012): the source is recorded when known
- tenant_memberships.accepting_work (boolean, not null, default true): false pauses automatic pool assignments

## Business mailbox and email tables (phase 2)

Design: docs/adr/0018-business-mailbox-imap-rich-email-and-live-inbox.md. One migration, V33. The mailbox password is stored like the tokens of the integration tables below (AES-256-GCM, `shared.crypto.TokenCipher`).

### mailbox_connections

The business mailbox (info@…), read over IMAP and sent from over SMTP with an app password. Shared: one live row per tenant, managed by members whose role changes the settings.

| Column             | Type         | Null | Notes                                                                                  |
| ------------------ | ------------ | ---- | -------------------------------------------------------------------------------------- |
| preset             | varchar(30)  | no   | GMAIL, OTHER                                                                           |
| email_address      | varchar(256) | no   | The mailbox's address, used as From. Shown in the settings                             |
| username           | varchar(256) | no   | For IMAP and SMTP sign-in; normally the address                                        |
| password_encrypted | text         | yes  | The app password. Null only after a disconnect. Never returned by the API              |
| imap_host          | varchar(255) | no   | e.g. imap.gmail.com                                                                    |
| imap_port          | integer      | no   | e.g. 993                                                                               |
| imap_security      | varchar(30)  | no   | TLS, STARTTLS                                                                          |
| smtp_host          | varchar(255) | no   | e.g. smtp.gmail.com                                                                    |
| smtp_port          | integer      | no   | e.g. 465                                                                               |
| smtp_security      | varchar(30)  | no   | TLS, STARTTLS                                                                          |
| sent_folder        | varchar(255) | yes  | Name of the folder flagged `\Sent`, found when connecting                              |
| inbox_uid_validity | bigint       | no   | UIDVALIDITY of INBOX when last read                                                    |
| inbox_last_uid     | bigint       | no   | Highest UID of INBOX already read; on connecting, the highest one then (no history)    |
| sent_uid_validity  | bigint       | yes  | The same for the Sent folder                                                           |
| sent_last_uid      | bigint       | yes  |                                                                                        |
| status             | varchar(30)  | no   | ACTIVE, NEEDS_RECONNECT                                                                |
| last_synced_at     | timestamptz  | yes  | End of the last sync that worked                                                       |
| last_error         | varchar(50)  | yes  | Code of the last failure (AUTH_FAILED, HOST_UNREACHABLE, TIMEOUT …); never server text |
| connected_by_id    | uuid         | no   | The member who connected it; FK (tenant_id, user_id) to tenant_memberships             |
| connected_at       | timestamptz  | no   |                                                                                        |

- Unique: (tenant_id) where deleted_at is null. Disconnecting soft-deletes the row and clears password_encrypted. CHECK: a row that is not deleted has a password; ports between 1 and 65535.
- Indexes: (tenant_id, connected_by_id); (status) where deleted_at is null, for the sync job to find connected tenants (reviewed exception, across tenants, ids only).

### message_attachments

A file uploaded for an email and, once sent, part of it. Owned: the owner is the member who uploaded it; once sent it follows its message's customer, lead or project for access, like the message.

| Column          | Type         | Null | Notes                                                     |
| --------------- | ------------ | ---- | --------------------------------------------------------- |
| sent_message_id | uuid         | yes  | FK to sent_messages; null until the email is sent         |
| file_name       | varchar(300) | no   | As uploaded; never part of a path                         |
| content_type    | varchar(100) | no   |                                                           |
| size_bytes      | bigint       | no   | At most 20 MB; an email's files together at most 10 MB    |
| storage_key     | varchar(500) | no   | `FileStorage` key, `<tenant_id>/<random uuid>` (ADR 0005) |

- Indexes: (tenant_id, sent_message_id), (tenant_id, owner_id, created_at) where sent_message_id is null, for the clean-up of uploads older than a day (row and file removed).
- The privacy export lists the attachments of the customer's messages; the purge deletes them with their files.

### email_signatures

A member's email signature in one business (a table of the messaging module, not a column of tenant_memberships, so only messaging writes it). Shared: visible and changed only by that member.

| Column    | Type | Null | Notes                                                                                                                           |
| --------- | ---- | ---- | ------------------------------------------------------------------------------------------------------------------------------- |
| user_id   | uuid | no   | FK (tenant_id, user_id) to tenant_memberships                                                                                   |
| body_html | text | no   | Cleaned HTML, at most 20,000 characters. Pictures point to `/api/v1/me/signature/images/{id}` and become inline parts when sent |

- Unique: (tenant_id, user_id) where deleted_at is null. Removing the signature soft-deletes the row.

### signature_images

A picture of a member's email signature. Shared: visible and changed only by that member.

| Column       | Type         | Null | Notes                                         |
| ------------ | ------------ | ---- | --------------------------------------------- |
| user_id      | uuid         | no   | FK (tenant_id, user_id) to tenant_memberships |
| content_type | varchar(100) | no   | image/png, image/jpeg                         |
| size_bytes   | bigint       | no   | At most 100 KB                                |
| storage_key  | varchar(500) | no   | `FileStorage` key                             |

- Index: (tenant_id, user_id). At most 2 live rows per member, checked by the service.

### New columns (V33)

- inbox_messages.direction (varchar(30), not null, default IN): IN for received mail, OUT for mail written in the business mailbox outside the CRM (read from its Sent folder). For OUT, from_email is the mailbox's address and to_email the outside address
- inbox_messages.to_email (varchar(256), null): set exactly when direction is OUT; index (tenant_id, lower(to_email)) where set, for access and purge of a person
- inbox_messages.mailbox_folder (varchar(30), null: INBOX, SENT), mailbox_uid_validity (bigint, null) and mailbox_uid (bigint, null): where a message read from the business mailbox sits, for marking it read there; null for mail through Postmark
- inbox_messages.mailbox_seen_pending (boolean, not null, default false): opened in the CRM, not yet marked read in the mailbox. Index (tenant_id) where true
- tenant_settings.inbox_lead_source_id (uuid, null): FK to lead_sources, a source of kind MANUAL; "Convert to lead" starts with it. The migration sets the MANUAL source named Email (case ignored) when there is one
- message_templates.body_html, sent_messages.body_html and sent_messages.sent_via (see those tables)
- meetings.type gets MEET and meetings.calendar_provider is added (see meetings)
- calendar_connections.provider gets GOOGLE; its unique index becomes (tenant_id, user_id) where deleted_at is null: one calendar connection per member
- notifications.type REPLY_RECEIVED is now also used for mail that joined a linked conversation by its headers (comment only)

## Integration tables (phase 2)

Design: docs/adr/0009-outlook-calendar-and-xero-invoices.md. Also in this sprint: roles.can_create_invoices (boolean, not null, default false; the migration sets it true for roles with can_manage_settings, new default Manager and Admin get true).

Tokens are stored encrypted (AES-256-GCM, a random nonce in front, base64 text). Nothing here is ever returned by the API.

### calendar_connections

Shared: one live row per member, visible only to that member (access is checked in the service, not by scope).

| Column                  | Type         | Null | Notes                                                                                                                                       |
| ----------------------- | ------------ | ---- | ------------------------------------------------------------------------------------------------------------------------------------------- |
| user_id                 | uuid         | no   | The member; FK (tenant_id, user_id) to tenant_memberships                                                                                   |
| provider                | varchar(30)  | no   | MICROSOFT, GOOGLE (V33, ADR 0018)                                                                                                           |
| account_email           | varchar(256) | no   | The Microsoft or Google account, shown in the settings. Personal information                                                                |
| refresh_token_encrypted | text         | yes  | Null only after a disconnect                                                                                                                |
| access_token_encrypted  | text         | yes  | Kept until shortly before it expires                                                                                                        |
| access_token_expires_at | timestamptz  | yes  |                                                                                                                                             |
| status                  | varchar(30)  | no   | ACTIVE, NEEDS_RECONNECT                                                                                                                     |
| connected_at            | timestamptz  | no   |                                                                                                                                             |
| sync_token              | text         | yes  | Google's sync token for reading changes back (V36, ADR 0020); null until the first full list, and after Google refuses it. Not a credential |
| pulled_at               | timestamptz  | yes  | When changes were last read back from Google (V36)                                                                                          |

- Unique: (tenant_id, user_id, provider) where deleted_at is null; V33 makes it (tenant_id, user_id), one calendar per member (connecting the other provider disconnects the first). Disconnecting soft-deletes the row and clears both token columns. CHECK: a row that is not deleted has a refresh token.

### xero_connections

Shared: at most one live row per tenant.

| Column                              | Type         | Null | Notes                                                                                                                                                     |
| ----------------------------------- | ------------ | ---- | --------------------------------------------------------------------------------------------------------------------------------------------------------- |
| xero_tenant_id                      | varchar(40)  | no   | The Xero organisation id, sent as Xero-tenant-id                                                                                                          |
| organisation_name                   | varchar(200) | yes  | Shown in the settings                                                                                                                                     |
| refresh_token_encrypted             | text         | no   |                                                                                                                                                           |
| access_token_encrypted              | text         | yes  |                                                                                                                                                           |
| access_token_expires_at             | timestamptz  | yes  |                                                                                                                                                           |
| status                              | varchar(30)  | no   | ACTIVE, NEEDS_RECONNECT                                                                                                                                   |
| sales_account_code                  | varchar(10)  | no   | Default 200                                                                                                                                               |
| hidden_invoice_fields               | varchar(200) | no   | Fields hidden on the invoice form, separated by commas: REFERENCE, BRANDING_THEME, ITEM, DISCOUNT, ACCOUNT, TAX_RATE, TAX_AMOUNT, TRACKING. Default empty |
| new_invoices_in_xero                | boolean      | no   | Default true. False: the CRM makes new invoices (ADR 0014) while those in Xero are still followed (V28)                                                   |
| connected_at                        | timestamptz  | no   |                                                                                                                                                           |
| connected_by_id                     | uuid         | no   | FK (tenant_id, connected_by_id) to tenant_memberships                                                                                                     |
| **Sync state (V30, docs/adr/0015)** |              |      |                                                                                                                                                           |
| sync_cursor                         | timestamptz  | yes  | Start of the last sync that succeeded; the next one asks Xero for changes since 5 minutes before it. Null: the next sync follows the open invoices by id  |
| last_full_sync_at                   | timestamptz  | yes  | Start of the last pass by id that covered every open invoice; one is due once a day                                                                       |
| last_sync_succeeded_at              | timestamptz  | yes  | Shown in the settings                                                                                                                                     |
| sync_failing_since                  | timestamptz  | yes  | When the failed syncs in a row began; null while syncing works                                                                                            |
| sync_failures                       | integer      | no   | Failed syncs in a row. Default 0                                                                                                                          |
| last_sync_error_code                | varchar(50)  | yes  | Why the last sync failed: AUTH, RATE_LIMITED, UNAVAILABLE, REJECTED, RECONNECT_NEEDED; never a message from Xero                                          |
| sync_paused_until                   | timestamptz  | yes  | Xero asked to wait (429 Retry-After); no sync before then                                                                                                 |
| sync_alerted_at                     | timestamptz  | yes  | When the admins were told that syncing fails; cleared by the next sync that succeeds                                                                      |

- Unique: (tenant_id) where deleted_at is null. Index: (xero_tenant_id) where deleted_at is null, for the webhook (V31). The refresh token is replaced and saved before the new access token is used, with the row locked.

### xero_contacts

Child of customers: access follows the customer.

| Column          | Type        | Null | Notes                              |
| --------------- | ----------- | ---- | ---------------------------------- |
| customer_id     | uuid        | no   | FK to customers                    |
| xero_tenant_id  | varchar(40) | no   | The organisation the contact is in |
| xero_contact_id | varchar(40) | no   |                                    |

- Unique: (tenant_id, customer_id, xero_tenant_id) where deleted_at is null.

### invoices

Owned: the owner is the project's owner at the time; access follows the project, like quotes follow their lead. The columns are listed in groups by meaning; their physical order in PostgreSQL differs (docs/adr/0015).

| Column               | Type          | Null | Notes                                                                                                                                                                                         |
| -------------------- | ------------- | ---- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Links**            |               |      |                                                                                                                                                                                               |
| customer_id          | uuid          | yes  | FK to customers. Null only for source CRM, after the privacy purge of the customer                                                                                                            |
| project_id           | uuid          | yes  | FK to projects. Null only for source CRM, after the privacy purge                                                                                                                             |
| quote_id             | uuid          | yes  | FK to quotes: the quote it was made from. Null only for source CRM, after the privacy purge                                                                                                   |
| share_percent        | numeric(9,2)  | no   | The subtotal as a percentage of the quote's when the invoice was made; above 100 when work was added                                                                                          |
| **Source**           |               |      |                                                                                                                                                                                               |
| source               | varchar(30)   | no   | Where the invoice is kept: XERO, CRM. Default XERO; never changes                                                                                                                             |
| source_invoice_id    | varchar(40)   | yes  | The invoice's id where it is kept (Xero's InvoiceID), set when Xero accepted it; null for CRM. Renamed from xero_invoice_id (V29)                                                             |
| **The form**         |               |      |                                                                                                                                                                                               |
| request_id           | uuid          | yes  | Made up by the form; the same form sent twice makes one invoice. Unique per tenant where not null                                                                                             |
| approve              | boolean       | no   | The member asked for an approved invoice; false makes a draft. Default false                                                                                                                  |
| reference            | varchar(255)  | yes  |                                                                                                                                                                                               |
| branding_theme_id    | varchar(40)   | yes  | Xero's id; null for the default theme                                                                                                                                                         |
| tax_mode             | varchar(30)   | no   | EXCLUSIVE, INCLUSIVE, NO_TAX. Default EXCLUSIVE                                                                                                                                               |
| **Status and dates** |               |      |                                                                                                                                                                                               |
| status               | varchar(30)   | no   | CREATING, FAILED, DRAFT, SUBMITTED, AUTHORISED, PAID, VOIDED, DELETED                                                                                                                         |
| invoice_number       | varchar(50)   | yes  | Given by Xero, or by the business's own numbering when an invoice made in the CRM is approved                                                                                                 |
| issue_date           | date          | no   |                                                                                                                                                                                               |
| due_date             | date          | no   | Copied from Xero on every sync                                                                                                                                                                |
| issued_at            | timestamptz   | yes  | When an invoice made in the CRM was approved                                                                                                                                                  |
| paid_at              | timestamptz   | yes  | When the CRM saw that it was paid; null while it is not. The sync follows it for 60 days more                                                                                                 |
| **Amounts**          |               |      |                                                                                                                                                                                               |
| gst_rate             | numeric(5,4)  | no   | From the quote                                                                                                                                                                                |
| subtotal_excl_gst    | numeric(18,2) | no   | The CRM's amounts at creation; Xero's are used from the first sync                                                                                                                            |
| gst_amount           | numeric(18,2) | no   |                                                                                                                                                                                               |
| total_incl_gst       | numeric(18,2) | no   |                                                                                                                                                                                               |
| amount_due           | numeric(18,2) | no   | Total at creation, then from Xero                                                                                                                                                             |
| amount_paid          | numeric(18,2) | no   | Default 0                                                                                                                                                                                     |
| **Content**          |               |      |                                                                                                                                                                                               |
| lines                | jsonb         | no   | The invoice lines sent to Xero: item, description, quantity, unit price, discount, account, tax rate, tracking. Written once                                                                  |
| contact              | jsonb         | no   | Name, email and phone of the customer when the invoice was made, to make the Xero contact. Written once; personal information. When a CRM invoice is approved it becomes the buyer as printed |
| issuer               | jsonb         | yes  | The business as printed (name, GST number, address, bank account, note), copied at approval; null for drafts and for Xero                                                                     |
| **Sync and changes** |               |      |                                                                                                                                                                                               |
| error_code           | varchar(50)   | yes  | Why it Failed; never a message from Xero                                                                                                                                                      |
| last_synced_at       | timestamptz   | yes  |                                                                                                                                                                                               |
| change_started_at    | timestamptz   | yes  | A member's change is being made in Xero since then; ignored after three minutes                                                                                                               |
| payment_request_id   | uuid          | yes  | Request id of the last payment sent to Xero, to recognise it when it is sent again                                                                                                            |
| overdue_notified_at  | timestamptz   | yes  | Cleared when the due date moves to a day that is not overdue                                                                                                                                  |

- Indexes: (tenant_id, project_id), (tenant_id, customer_id), (tenant_id, quote_id), (tenant_id, owner_id), (tenant_id, team_id); a partial index on status in (CREATING, DRAFT, SUBMITTED, AUTHORISED) for the hourly sync; (tenant_id, invoice_number) where it is set (V27).
- Unique: (tenant_id, source, source_invoice_id) where source_invoice_id is not null (V29); (tenant_id, invoice_number) for source CRM (V26).
- CHECK: an invoice that is not source CRM has a customer, a project and a quote; an AUTHORISED, PAID or VOIDED CRM invoice has a number and an issuer (V26, docs/adr/0014-own-invoices.md).

### invoice_payments

Child of invoices; only for invoices made in the CRM. V26.

| Column     | Type          | Null | Notes                                                                            |
| ---------- | ------------- | ---- | -------------------------------------------------------------------------------- |
| invoice_id | uuid          | no   | FK to invoices                                                                   |
| request_id | uuid          | no   | Made up by the form, so a payment sent twice is recorded once. Unique per tenant |
| paid_on    | date          | no   | Day the money came in, in the business's time zone                               |
| amount     | numeric(18,2) | no   | Above zero                                                                       |
| reference  | varchar(255)  | yes  |                                                                                  |

- Index: (tenant_id, invoice_id). Removing a payment sets deleted_at.

## Delivery tables (phase 2)

Design: docs/adr/0010-delivery-wrap-up.md. Also in this sprint: quotes.answer_token, answered_at, answered_by_name and answer_note, tenant_settings.review_auto_request and default_checklist_items (see those tables), and the audit_logs actions CHECKLIST_SIGN and CHECKLIST_REOPEN (V15; entity_type PROJECT, no personal values).

### reviews

Owned: the owner is the project's owner at the time; access follows the project, like quotes follow their lead. V14.

| Column          | Type          | Null | Notes                                                                                           |
| --------------- | ------------- | ---- | ----------------------------------------------------------------------------------------------- |
| customer_id     | uuid          | no   | FK to customers                                                                                 |
| project_id      | uuid          | no   | FK to projects                                                                                  |
| token           | varchar(43)   | no   | Random, base64url; the customer link. Unique across tenants, looked up before a tenant is known |
| requested_at    | timestamptz   | no   | The last time the email was sent                                                                |
| requested_by_id | uuid          | yes  | The member who asked; null when asked automatically                                             |
| rating          | smallint      | yes  | 1 to 5; null until answered                                                                     |
| comment         | varchar(2000) | yes  | Personal information                                                                            |
| answered_at     | timestamptz   | yes  |                                                                                                 |

- Unique: (tenant_id, project_id) where deleted_at is null; (token).
- Indexes: (tenant_id, customer_id), (tenant_id, owner_id), (tenant_id, team_id).

### project_checklists

Child of projects. V15.

| Column                  | Type         | Null | Notes                                                                          |
| ----------------------- | ------------ | ---- | ------------------------------------------------------------------------------ |
| project_id              | uuid         | no   | FK to projects                                                                 |
| signed_at               | timestamptz  | yes  | Null while not signed off                                                      |
| signer_name             | varchar(200) | yes  | Personal information                                                           |
| signed_by_id            | uuid         | yes  | The member who collected the signature                                         |
| signature_attachment_id | uuid         | yes  | FK to attachments; the PNG of the signature                                    |
| items_changed_at        | timestamptz  | no   | When the items were last saved; saving always changes it, so the version moves |

- Unique: (tenant_id, project_id) where deleted_at is null.
- CHECK: signed_at, signer_name, signed_by_id and signature_attachment_id are all set or all null.

### project_checklist_items

Child of project_checklists; replaced as a whole when the list is saved, like quote_package_lines. V15.

| Column       | Type         | Null | Notes                    |
| ------------ | ------------ | ---- | ------------------------ |
| checklist_id | uuid         | no   | FK to project_checklists |
| line_no      | integer      | no   |                          |
| text         | varchar(200) | no   |                          |
| is_done      | boolean      | no   |                          |

## Other tables

### notifications

| Column      | Type        | Null | Notes                                                                                                                                                                   |
| ----------- | ----------- | ---- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| user_id     | uuid        | no   | Recipient                                                                                                                                                               |
| type        | varchar(30) | no   | TASK_DUE, RECORD_ASSIGNED, MENTION, QUOTE_ACCEPTED, QUOTE_DECLINED, INVOICE_OVERDUE, INVOICE_PAID, REPLY_RECEIVED, REVIEW_RECEIVED, XERO_SYNC_FAILING (about no record) |
| entity_type | varchar(30) | yes  | CUSTOMER, LEAD, PROJECT, TASK, QUOTE                                                                                                                                    |
| entity_id   | uuid        | yes  | The UI builds the text and the link from type and entity                                                                                                                |
| read_at     | timestamptz | yes  |                                                                                                                                                                         |

Index: (tenant_id, user_id, read_at, created_at desc).

### privacy_requests

| Column        | Type        | Null | Notes                                                |
| ------------- | ----------- | ---- | ---------------------------------------------------- |
| type          | varchar(30) | no   | ACCESS, CORRECTION, PURGE                            |
| status        | varchar(30) | no   | OPEN, COMPLETED, DECLINED                            |
| customer_id   | uuid        | yes  | FK to customers; cleared when the customer is purged |
| received_at   | timestamptz | no   |                                                      |
| due_at        | timestamptz | no   | Response deadline                                    |
| completed_at  | timestamptz | yes  |                                                      |
| handled_by_id | uuid        | yes  | The member who handled it                            |
| outcome_note  | text        | yes  | No personal information                              |

Purging a customer also purges its leads and everything linked to them.

### import_jobs

| Column                                 | Type         | Null | Notes                                                |
| -------------------------------------- | ------------ | ---- | ---------------------------------------------------- |
| entity_type                            | varchar(30)  | no   | CUSTOMER, LEAD                                       |
| status                                 | varchar(30)  | no   | PENDING, RUNNING, COMPLETED, FAILED                  |
| file_name                              | varchar(300) | no   |                                                      |
| total_rows, imported_rows, failed_rows | integer      | no   | Default 0                                            |
| errors                                 | jsonb        | yes  | Row number, column and error code; never cell values |
| completed_at                           | timestamptz  | yes  |                                                      |

## Confirmed decisions

2026-12-17:

1. A user can belong to several tenants (docs/adr/0001-initial-architecture.md).
2. When a user changes team, team_id on the records they own changes with them.
3. Linked rows use separate link columns instead of related_type and related_id, because PostgreSQL cannot enforce a foreign key on the latter.
4. A task's assignee is its owner_id.

2026-12-18 (docs/adr/0002-domain-model.md): 5. Leads replace opportunities and carry the quote amount; there is no opportunities table. 6. accounts and contacts are replaced by one customers table; a customer is one person. 7. Winning a lead creates a project. 8. Roles, lifecycle stages, lead sources and enquiry types are rows per tenant, not enums. 9. Money columns use the tenant's currency; there is no currency column for now.
