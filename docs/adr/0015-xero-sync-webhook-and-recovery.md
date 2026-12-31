# 0015 Xero webhook, incremental sync and recovery from failed syncs

- Date: 2026-12-25
- Status: Proposed

## Context

- ADR 0009 follows invoices in Xero by polling: every hour one job per business asks Xero for its open invoices by id. A status or payment made in Xero can be up to an hour old in the CRM, and webhooks were left out
- When a sync fails, the CRM writes a log line and waits for the next hour. It does not back off, ignores Xero's Retry-After and keeps no record of the failure, so a business whose sync has stopped is not told. A token Xero refuses is the only failure a business sees (NEEDS_RECONNECT)
- Another invoicing platform, such as Hnry, may be added later but is not planned now. The names should leave room for it without suggesting one table for every third party: calendar (Microsoft 365) and lead ads (Meta) already keep their own connection tables
- What Xero offers (developer.xero.com, Webhooks and Rate limits):
  - A webhook event carries only the organisation id (`tenantId`), the resource id (the InvoiceID), the event type and its time, not the invoice itself
  - Every delivery is signed in `x-xero-signature`: the HMAC-SHA256 of the body with the app's webhook key, base64 encoded. The address must answer 2xx to a correctly signed body and 401 to any other ("intent to receive"), within 5 seconds
  - A failed delivery is retried less and less often for 24 hours. After that the subscription is disabled until someone re-enables it in the developer console
  - Limits per organisation: 5 calls at a time, 60 a minute, and 1,000 a day on a free plan or 5,000 on a paid plan. A refused call gets 429 with Retry-After

## Decision

### Names

- **One platform, its own names.** Everything that belongs to Xero keeps Xero in its name: `xero_connections`, `xero_contacts`, the `Xero*` classes, the `/xero` paths. A second platform gets its own tables, classes and package (for example `hnry_connections`, `invoicing/provider/hnry`). Existing names are not renamed then. There is no shared `provider` table: it would read as the place for every third party
- **The one shared pair is on the invoice.** Where an invoice is kept and its id there belong together: `invoices.source` (XERO, CRM, later others) and `invoices.source_invoice_id`, renamed from `xero_invoice_id`. It is unique per `(tenant_id, source, source_invoice_id)`. A new platform adds a `source` value, not a column. The API field becomes `sourceInvoiceId`, and the web app shows the "Open in Xero" link only when `source` is XERO
- **Grouped by meaning.** The fields of `Invoice` and the column list of `invoices` in docs/database-schema.md are ordered in groups (links, source, the form, status and dates, amounts, content, sync and changes); other entities follow when they are changed, so `source` and `source_invoice_id` sit side by side. The physical column order in PostgreSQL stays as it is: new columns can only be added at the end, and rebuilding `invoices` (referenced by payments, guarded by triggers and checks) is not worth the risk for readability

### Sync

- **Incremental.** The hourly job, the webhook and "sync now" all ask Xero only for the invoices changed since the connection's cursor (`If-Modified-Since`), page by page. Xero answers 304 when nothing changed. The request goes back 5 minutes further, so that changes made during the last run are not missed. Invoices whose id matches one of the business's invoices are updated as before. The cursor moves to the start of the run only when the whole run succeeded and every changed invoice was copied. A failed run leaves the cursor where it was, so the next run that succeeds fetches what the failed one missed
- **Too many changes.** One run reads at most 10 pages (1,000 invoices). When there are more, for example after a long pause, the run follows the open invoices by id instead and then moves the cursor. Otherwise the same pages would be read again on every run and the cursor would never move
- **Only the CRM's own invoices.** The incremental request sets `createdByMyApp=true`. A business's Xero also holds invoices made by hand, repeating invoices, invoices from other apps, and bills, which GET Invoices returns as well. Without the filter these would be fetched page by page and then thrown away. That would use up the business's Xero calls and bring other people's names and email addresses into the CRM for nothing. Invoices made in Xero itself are still not imported
- **Once a day by id.** Once a day, and whenever there is no cursor (the first run after this change, a reconnect or a full resync), the job follows the open invoices by the ids the CRM keeps, as it does today. One pass asks about at most 1,000 invoices (5 batches of 200), those asked about longest ago first; a business with more gets the rest with the next pass. A pass counts as the daily one and sets the first cursor even then, so a large business still becomes incremental. Only a pass by id sets a missing cursor, so a run that was already going cannot undo a full resync or a reconnect. This catches what the incremental request cannot see:
  - Xero does not update an invoice's modified time for some changes, for example a new due date on a partly paid invoice
  - `createdByMyApp` might miss CRM invoices after the business connects again, or if the CRM moves to another Xero app
- Which businesses are synced does not change: those with open invoices, invoices paid in the last 60 days or invoices stuck in CREATING
- **The hourly run does the housework.** Telling owners about overdue invoices and making stuck invoices again stay in the hourly run. The webhook, "sync now", a full resync and the retries only sync, so they do not queue a new job for every stuck invoice each time

### Webhook

- **`POST /api/v1/public/xero/webhook`**, outside the session, like the Meta webhook (ADR 0013). The body is read as bytes, limited in size, and its signature is compared in constant time. The same check answers Xero's intent to receive. Without a configured webhook key (`crm.integrations.xero.webhook-key`) every delivery is refused
- For each event the webhook finds the ACTIVE connections of that Xero organisation. Several businesses may have connected the same organisation, so there may be more than one. It queues a sync of each of these businesses and answers at once
- This lookup reads across tenants before any tenant is known. It is added to the reviewed exceptions in docs/architecture.md: it reads tenant ids only, through a new index on `xero_connections (xero_tenant_id)`
- **One sync for a burst.** The events of one business within a minute lead to one sync, not one per event, to stay inside Xero's limits. The job id comes from the business and the minute, and JobRunr ignores a job whose id it already has. "Sync now" and a full resync are queued the same way, so repeated clicks within a minute queue one sync
- **No inbox table.** The queued JobRunr job is already stored in PostgreSQL and is retried, and a sync can safely run twice. So a delivery that comes again does no harm
- **The webhook only makes changes arrive sooner.** The hourly sync stays and catches every event that was lost, including those during a disabled subscription

### Failed syncs

- **Kinds of failure.** A failed call to Xero is one of four kinds:
  - **Rate limited** (429): the business's sync pauses until Retry-After (`sync_paused_until`). A wait of up to an hour is queued again for that time; a longer one (the daily limit) is left to the hourly run, which skips the business until the pause ends
  - **Unavailable** (5xx, network error, timeout): tried again after 2, 10 and 30 minutes, then left for the next hour. Every run that fails during one run of trouble asks for the same retries (the job id comes from the business, `sync_failing_since` and the attempt), so there is one chain, not one per failed run
  - **Refused token**: as today, the access token is dropped. When the refresh token is refused too, the connection becomes NEEDS_RECONNECT
  - **Rejected** (Xero refuses the request itself): not tried again; recorded
- **Sync state on the connection.** Each connection records the time of its last successful sync, the number of failures in a row and the last error code. These change only through methods of `XeroConnection` that hold the rules
- **Alert once.** The members who may manage settings get one notification, and the settings page shows the problem, when:
  - syncs have failed without a break for 3 hours (`sync_failing_since`), also while Xero asked to wait, or
  - the connection needs reconnecting, told by whichever finds it first: the sync, making an invoice or a member's change

  Counting failures instead would alert during a short outage: with the retries after 2, 10 and 30 minutes, three failures come within 12 minutes. The next successful sync clears the alert, so a later problem alerts again

- **By hand.** A member who may make invoices can refresh one invoice from Xero at once, and still sync the whole business now (already there). A member who may manage settings can ask for a full resync (`POST /invoices/full-sync`), which clears the cursor and queues a sync that follows every open invoice by id

## Consequences

- Statuses and payments made in Xero usually reach the CRM within a minute instead of within the hour, provided the check below confirms that payments raise invoice events
- About 30 to 60 calls a day per organisation: one incremental call an hour, the syncs the webhook starts, and the daily pass by id (one call per 40 open invoices). That is well under Xero's limits
- Setting up the webhook is manual, outside the code:
  - in the Xero developer console: subscribe to INVOICE events, enter the address and start the intent to receive check
  - in production: put the webhook key in the environment
- One more reviewed cross-tenant exception, one more index and one new notification type (activities.spi)
- Adding a platform later means new tables, a new package and a new `source` value. The invoice table needs no new column
- Not done: importing invoices made in Xero, a daily comparison of totals, a table of failed events
- Checked: JobRunr does not save a job whose id already exists (`JobScheduler.enqueue(UUID, …)` and `schedule(UUID, …)`); it logs that the job was skipped. One sync per burst and one retry chain rely on this
- Still to check in a Xero demo company:
  - whether recording a payment raises an invoice event and changes the invoice's modified time
  - whether invoices the CRM made before a business reconnected still count as `createdByMyApp`
