# 0007 Email, SMS and the inbox

- Date: 2026-12-21
- Status: Accepted

## Context

- Phase 2, Sprint 12: members send emails and SMS to customers from the CRM (with templates, and a quote as a PDF), and the business receives email in the CRM: replies to what it sent, enquiries forwarded by hand, and enquiries that third-party platforms only send as email (ADR 0006 left those for this sprint)
- Sending and receiving mail needs an outside provider: the application server has no mail server, and mail sent from a shared VPS address lands in spam
- Options for receiving mail:
  - A forwarding address per business, received by the mail provider and posted to the CRM as a webhook (chosen)
  - Connecting each member's Microsoft 365 or Gmail mailbox with OAuth: the fullest experience, but needs app registrations and Google's review of mailbox scopes. Planned with the calendar integration (Sprint 14)
  - Polling a mailbox over IMAP: needs the business's mailbox password, which Microsoft and Google no longer accept for ordinary accounts
- Options for the provider: Postmark (chosen for email: inbound and outbound in one service, plain JSON over HTTPS, delivery and bounce webhooks) and Twilio (SMS); Amazon SES would also work

## Decision

### Providers behind interfaces

- `EmailSender` (in shared.mail, so the invitation mail of Sprint 1 reuses it) and `SmsSender` (messaging) are interfaces with one real implementation each, `PostmarkEmailSender` and `TwilioSmsSender`, called through Spring's `RestClient` over the providers' HTTP APIs. No provider SDK is added, so no new Maven dependency
- Credentials and addresses come from configuration (environment variables, never the database or Git): the Postmark server token and webhook secret, the Twilio account SID, auth token and sender, the sending domain and the inbound domain. When they are missing (local development, tests) a sender that delivers nothing is used: it accepts the message, returns a fake provider id and logs only the status. The real implementations are switched on by configuration, not by profile
- One sending domain for the whole platform (verified in Postmark with SPF and DKIM). A business's own domain is not supported yet

### Sending

- A message is always sent from a record: a customer, lead, project or quote page. So every sent message has a customer, and the CRM keeps it as an EMAIL or SMS activity on that record. The inbox "Reply" button opens that form on the record the email was saved to
- Email goes out as: From "Member name (Business name)" at the platform's sending address; Reply-To `reply+<token>@<inbound domain>`, where the token is random and belongs to this one message; body as plain text. Plain text only, no HTML and no tracking of opens or links
- SMS goes out from an alphanumeric sender ID made from the business name (11 characters at most, letters and digits), one-way: customers cannot reply by SMS yet. Whether New Zealand needs the sender ID registered with Twilio is checked before go-live
- The request only stores the message (QUEUED) and its activity; a JobRunr job, carrying the tenant id, calls the provider and moves the message to SENT or FAILED with an error code. A failure is retried a few times for provider or network errors, never for a refused address or number. Delivery news comes back by webhook: Postmark delivery, bounce and spam complaint for email, Twilio's status callback for SMS. They set DELIVERED, BOUNCED or FAILED on the message
- A quote is emailed with its PDF attached, from the same writer as the download (ADR 0004). No other attachments are sent
- Limits: one recipient per message (no Cc or Bcc); at most 5000 characters of body (SMS 1000, sent as however many parts the provider makes); per business 100 SMS in any 24 hours (configurable) so a mistake or a stolen session cannot run up a bill
- Templates are text with words in braces ({name}, {project}, {amount}, {me}, {business}). The server fills them for a chosen record and returns the result for the member to read and change; what is sent is the text the member confirmed, not the template. Unknown words stay as typed
- Only one-to-one messages are sent here, to a customer a member picked. Bulk sending, marketing content and the consent and unsubscribe rules for it belong to Sprint 13 (campaigns)

### Receiving

- Each business has one inbox address, `<inbox key>@<inbound domain>`, and each source of kind PLATFORM has its own, `<mail key>@<inbound domain>`. Keys are 32 lowercase hex characters (128 random bits), because mail systems may lower-case an address. The inbound domain points its MX records to Postmark, which posts every message to one webhook, `POST /api/v1/public/inbound/email`
- The webhook is outside the session (no cookie, no CSRF) and is protected by the Basic authentication Postmark puts in the webhook URL, compared in constant time with a configured secret (`crm.messaging.postmark.inbound-secret`). Wrong credentials get 403 (Postmark stops retrying on 403). The body is limited to 10 MB
- The recipient (`OriginalRecipient`) decides where a message goes, one cross-tenant lookup by key, a reviewed exception to the tenant filter like the intake key of ADR 0006:
  - `reply+<token>`: an answer to a message the CRM sent. It is filed straight away as an EMAIL activity on the record of that message, and the member who sent it gets a notification. It also appears in the inbox, marked as filed
  - the inbox key: a message for the business. It waits in the inbox for somebody to deal with it
  - a platform source's mail key: the message becomes a pool enquiry of that source, by the rules of the pool (docs/domain-model.md). The sender's name and reply address, the subject (as the detail) and the text (as the message) are used as they are; no phone number or other field is read out of the text, because every platform writes differently. A message without a usable name or address is kept in the inbox instead
  - anything else, or a key of a hidden source: dropped, but answered 200 so the provider does not retry
- A message is dropped (answered 200, nothing stored) when it is marked as spam by the provider (`X-Spam-Status: Yes`), has no sender, comes from an automatic sender (`Auto-Submitted` other than `no`, or `Precedence: bulk` or `junk`), or has a Message-ID the business already has. The same business is limited to 120 messages a minute; over the limit the answer is 429 and Postmark retries later
- Only the plain text is stored (the HTML part is used only when there is no text part, with its tags removed), cut at 50,000 characters, and it is shown as plain text. Mail is a classic way to bring script into a page, so no HTML from outside is ever rendered. Attachments are not kept; the message shows how many there were and their names, and the member asks the sender to use another way. (Photos from customers matter to trades, so keeping attachments as files is a likely next step; it needs the virus-scanning decision first)
- The sender is matched to a customer by email (case ignored) and to leads by their email when it is read, not stored, so it follows later changes. A match is shown only for records the member may open; otherwise the screen says only that the address belongs to somebody they cannot open
- The inbox is shared: everybody whose role has the switch "use the inbox" (and admins) sees all inbox messages, whatever their access scope, because nobody owns a message that nobody has dealt with. What they can do with it follows the record: saving it to a record, or creating a lead, needs access to that record
- Saving a message to a customer, lead or project creates an EMAIL activity on it (the member who saved it is the activity's author; it keeps the message's time) and marks the message as filed. Creating a lead from a message opens the new-lead page with the sender prefilled and, once the lead is saved, saves the message to it (two requests: if the second fails the message stays unfiled and can be saved by hand)
- A message nobody wants (junk that got through) is deleted; deleted messages are hidden like every other row

## Consequences

- No new dependency. The mail and SMS providers can be replaced by writing another implementation of the interface; the stored data does not name them except in the provider id column
- Replies are threaded by an address token, not by mail headers, so a reply works even when the customer's mail program drops the headers. A customer who writes a new mail instead of replying goes to the inbox
- Mail sent from the platform domain says "via" the platform's address; the business's own name appears only as the display name. Business-owned domains and mailbox connections come later
- Message text is personal information. It is never logged, not even on a failure (logs hold the status, the tenant id and message id), and it is part of access, correction and purge of a person: sent messages follow their customer; inbox messages are found by the sender's email (docs/domain-model.md)
- The inbox address and the keys show in the settings; a member who changes settings can replace a key, and the old address stops working at once
- The webhooks must be reachable by the providers (HTTPS), and the proxy must not write the path of `/api/v1/public/` requests to its access logs (the pre-production list in docs/architecture.md)
- SMS is one-way, to one recipient, and has a daily cap; there is no opt-out handling yet (Sprint 13). Sending is limited to what a member writes to a customer about their own job
- Attachments of received mail are lost for now, and received mail has no HTML view
- In-memory limits for inbound mail reset on restart and are per instance, like ADR 0006
