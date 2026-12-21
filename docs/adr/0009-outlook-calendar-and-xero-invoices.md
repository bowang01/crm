# 0009 Outlook calendar, Teams links and Xero invoices

- Date: 2026-12-22
- Status: Accepted

## Context

- Phase 2, Sprint 14: meetings should appear in the member's own Outlook calendar with a Teams link when needed, and a won project should become an invoice in the business's Xero organisation, with a reminder when it is overdue
- Meetings so far live only in the CRM and the CRM sends no invitations (domain-model, "Activities, tasks and meetings"). `meetings.calendar_event_id` and `meetings.join_url` were reserved for this sprint
- Both services use OAuth 2.0 and need an app registration at Microsoft (Azure) and at Xero. The registrations belong to the CRM product, not to a business; each business or member only gives consent
- ADR 0007 planned mailbox access with the calendar integration. It stays out of this sprint: it needs a wider Microsoft scope and Google's review for Gmail

## Decision

### Shared rules for both integrations

- One interface per service (`CalendarClient`, `XeroClient`), plain HTTPS through RestClient, no SDK, like the mail providers of ADR 0007. Without the app's client id and secret a Local implementation is used: it only logs, invents event ids and a join link, and answers invoice calls from memory, so development and the unit tests need no account
- Tokens are stored encrypted with AES-256-GCM. The key is `crm.integrations.token-key` (32 bytes, base64), in the environment and never in Git. Without it nobody can connect, and the API answers `INTEGRATION_NOT_CONFIGURED`. A token never appears in a log, an export or an API response
- The sign-in flow is the authorisation code flow with PKCE. The `state` value and the PKCE verifier are kept in the HTTP session, so the callback must come back in the same browser session of the same member. The callback address is `crm.public-base-url` + `/api/v1/integrations/{provider}/callback`
- Calls to the service run in JobRunr jobs carrying the tenant id, retried 3 times. A request of a member never waits for the service, except the short calls of the connect page
- Connecting, disconnecting and a connection that stops working are written to the audit log (CONNECT, DISCONNECT) and shown in the settings page
- A refresh token that the service refuses (revoked, expired, password changed) marks the connection NEEDS_RECONNECT; jobs stop calling the service, and the member or admin sees a banner on the settings page

### Outlook calendar and Teams

- Each member connects their own Microsoft 365 account (work or school; the common endpoint). Scopes: `offline_access`, `Calendars.ReadWrite`, `User.Read`. Microsoft returns a new refresh token when one is used, and the CRM stores it; refreshing needs the connection row locked so two jobs do not use the old token at once
- One way only: the CRM writes to Outlook. Changes made in Outlook are not read back, and the CRM stays the record. Doing this keeps Graph change notifications (a public webhook with renewal every few days) out of this sprint
- A meeting of a member with a connection is written to their primary calendar:
  - Planning a meeting queues "create event"; changing it queues "update event"; deleting it, or deleting its lead, project or customer, queues "delete event"
  - Saving the result of a meeting leaves the event as it is
  - Handing the meeting to a member over removes the event from the old owner's calendar and creates it in the new owner's, if connected. `meetings.calendar_user_id` says whose calendar holds the event
  - Invited people (`attendees`) become Outlook attendees, so Outlook sends the invitation. This replaces "the CRM sends no invitations"
  - Start and end are sent in UTC; the location is the meeting's place; the body holds the note. The title is the meeting title, which may contain the customer's name: it leaves the CRM, see the privacy section
- A meeting of type Teams asks Graph for an online meeting (`isOnlineMeeting` true, provider `teamsForBusiness`). The join link in the response is stored in `meetings.join_url` and shown in the CRM. A meeting changed from Teams to another type turns the online meeting off. A meeting whose owner has no connection works as before, without a link; the page offers "Connect Outlook"
- A failed sync leaves the meeting saved and shows "Not in Outlook" with the reason code on the meeting; the member can retry. The sync state is per meeting (`calendar_sync_state`)
- The event can be edited or deleted in Outlook by the member. When the CRM then updates a deleted event, Graph answers 404 and the CRM creates the event again; when the CRM deletes one that is already gone, that is a success

### Xero invoices

- One Xero organisation per business, connected by an admin (or a role with the settings switch). Scopes: `offline_access`, plus the granular accounting scopes for invoices and contacts (Xero assigns granular scopes to apps created after 2 March 2026; the exact names are set when the app is registered). The connection stores the organisation id Xero returns from `/connections` and sends it as `Xero-tenant-id`
- Xero rotates the refresh token on every use and the old one stops working at once. The CRM reads and writes the connection row under a lock, saves the new refresh token before it uses the new access token, and keeps the access token until shortly before it expires. An unused refresh token expires after 60 days, so a business that never invoices has to reconnect
- An invoice is made from a project. The member chooses a quote of that project and a share of it (default 100%, for deposits and progress payments). The CRM posts one `ACCREC` invoice with status DRAFT, amounts exclusive of GST, the quote's lines (or one line "Deposit 40% of quote Q-0001" when the share is less than 100%), the GST rate stored on the quote, and a due date of today plus the tenant's `payment_days`. Xero numbers the invoice. DRAFT lets the business check the invoice in Xero before it goes out; the CRM does not email it
- The call is made by a job with the invoice row's id as the `Idempotency-Key`, so a retry after a timeout cannot create a second invoice
- The sales account code of the business is a setting of the Xero connection (default 200); the tax types are the New Zealand GST on income and no GST. Both are checked against a real organisation when it is first connected
- The customer becomes a Xero contact the first time: the CRM looks for a contact with the customer's email, otherwise creates one with name, email and phone. The link is kept in `xero_contacts` so the next invoice reuses it
- Status and payments come back by polling, not webhooks (webhooks need a public address, a signature check and a replay plan): an hourly job asks Xero for the open invoices of each connected business in batches of 40 ids and updates status, number, due date, amount due and amount paid. Everything else about an invoice is edited in Xero
- An invoice that is AUTHORISED, has an amount due and a due date before today (in the tenant's time zone) sends one INVOICE_OVERDUE notification to the project's owner. If the due date later moves into the future, it can be sent again
- Only invoices made through the CRM are tracked; invoices a business makes in Xero by itself are not imported
- Invoices follow their project for access, like quotes follow their lead. Creating one needs the role switch `can_create_invoices` (on for Manager and Admin)

### Privacy

- Outlook: a meeting's title, place, note and attendees' emails are sent to Microsoft. Xero: the customer's name, email and phone are sent. The settings pages say so before the connection is made, and the business's privacy statement has to mention it (IPP 11 allows disclosure when it was a purpose of collection)
- Export of one person lists the calendar event ids and the invoices of the customer. Correction in the CRM does not change the Xero contact or an Outlook event; the export says the copy outside the CRM stays
- The purge of a customer removes the invoice rows and the `xero_contacts` row and queues "delete event" jobs for their meetings' Outlook events (the job carries only the owner's user id and the event id). It cannot delete the contact or invoices in Xero: accounting records have to be kept for 7 years (Tax Administration Act), so the purge notes that the business keeps them in Xero
- Logs never contain tokens, titles or contact data. An error from a service is logged by status code only

## Implementation notes

- Xero's tokens belong to the business, so one row of `xero_connections` per business is read under a lock while the refresh token is used. A refused refresh marks the connection NEEDS_RECONNECT
- The customer's contact data and the invoice lines are copied into the invoice row (`contact`, `lines`) when the invoice is made, so the background job needs no access to the customer or the quote. The privacy purge deletes both with the invoice
- An invoice is a row in the CRM from the moment it is accepted (CREATING). A refused or unreachable Xero makes it FAILED with a code; a member with the switch can try again. The job uses the invoice id as the `Idempotency-Key`, so a retry after a timeout does not make a second invoice
- Contact names are unique in Xero: when a new name is refused the contact is made again with the start of the customer's id added to the name

## Consequences

- No new dependency
- Two new modules: `calendar` (connections, sync jobs) and `invoicing` (Xero connection, invoices, polling). Token encryption (`shared.crypto.TokenCipher`) and the OAuth helpers they both use live in `shared`; `calendar` and `invoicing` may use `sales`, `activities` and `settings`; `activities` does not depend on `calendar`: it calls a listener interface in `activities.spi` that `calendar` implements, and `sales` does the same for `invoicing` (deleting a project or customer)
- Before going live: register an Azure app (redirect address, `Calendars.ReadWrite`) and a Xero app; set `CRM_INTEGRATIONS_TOKEN_KEY`, `CRM_INTEGRATIONS_MICROSOFT_CLIENT_ID` and `…_CLIENT_SECRET`, `CRM_INTEGRATIONS_XERO_CLIENT_ID` and `…_CLIENT_SECRET`, and `CRM_PUBLIC_BASE_URL`. Customers' organisations may need an administrator to approve the Microsoft app
- Google Calendar, two-way sync, payments recorded from the CRM, importing Xero's own invoices and Xero webhooks are not part of this sprint
