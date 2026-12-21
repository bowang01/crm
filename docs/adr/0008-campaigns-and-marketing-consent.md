# 0008 Campaigns and marketing consent

- Date: 2026-12-21
- Status: Proposed

## Context

- Phase 2, Sprint 13: a business sends marketing to groups of its customers, once or on a repeat, for example a yearly service reminder
- Sprint 12 (ADR 0007) sends one-to-one messages only and has no consent or unsubscribe rules
- The Unsolicited Electronic Messages Act 2007 asks for consent, accurate sender information and a free, working unsubscribe facility in every commercial electronic message; unsubscribing takes effect within 5 working days
- SMS: Twilio and Vonage say New Zealand operators do not deliver alphanumeric sender IDs and need a dedicated short code, which takes weeks to get. A one-way sender also cannot receive STOP

## Decision

### Email only

Campaigns send email. SMS campaigns wait until the business has a short code and the opt-out rule for SMS is confirmed. Consent is kept per channel (email and SMS) from the start, so SMS campaigns need no new consent data.

### Consent

- Only a recorded consent counts. A customer who was never asked receives no campaign; no consent is inferred from earlier work
- Consent belongs to the customer, so the sales module keeps it: the current state per channel on the customer, and every change in a history table with when, how and by whom. The history is the proof of consent
- It comes from a member (recording what the person said), from a tick box on the website form, or from the unsubscribe page (only to unsubscribe)
- A tick on the form never undoes an unsubscribe: anyone can send the form with someone else's address. Only a member can record consent again

### Segments

A segment is a saved rule, not a list of people: who matches is worked out when it is shown and again at every send. The rule is stored as JSON in one column, as it is always read and written whole.

### Campaigns

- A campaign has a name, a segment, a subject, a text, a send time and a repeat (once, weekly, monthly). It is owned by a member, and reaches only customers that owner may open (and Enquiry only customers), also when a background job sends it
- A job looks every minute for due campaigns. For each it works out the recipients, saves one row per person with the address used, and queues one JobRunr job per row, carrying the tenant id. One job per person keeps retries and delivery news simple; Postmark's batch endpoint is not used
- A segment with a time condition (last project completed, first contact) reaches a person once per campaign for the same event, so a weekly or monthly reminder is not repeated
- If both time conditions are present, the last project completion identifies the event. The first contact date still limits who matches.
- Each recipient row commits before its JobRunr job is published. The next scan can publish rows left queued by an interruption. The sender checks the current address, access and consent again. If Postmark may have accepted an interrupted attempt, the CRM records it as delivery unknown and lets a later webhook confirm it.

### Sending and unsubscribing

- Campaign email goes through Postmark's broadcast message stream, apart from the one-to-one mail, so complaints about marketing do not hurt quotes and replies
- The CRM manages unsubscribing itself (Postmark's "Custom" handling, which Postmark has to approve). Postmark's own handling keeps the list at the provider, on the one account all tenants share
- Every email ends with the business's name and contact details and an unsubscribe link, and carries the List-Unsubscribe and List-Unsubscribe-Post headers
- The link holds a random token of that one recipient row. Opening it shows a page with a button; only the button (or the mail program's one-click POST) unsubscribes, because mail scanners open links. The endpoint is public, under /api/v1/public/, and finds the tenant by the token: a reviewed exception to the tenant filter, like the intake key of ADR 0006. The link does not expire
- A spam complaint unsubscribes the person; a hard bounce is shown on the recipient
- Replies go to the business's inbox address, or to the owner's email when no inbound domain is configured
- A business sends at most 2000 campaign emails in any 24 hours (configurable)

## Consequences

- No new dependency
- A new module, campaigns. Delivery news reaches it through an interface in messaging.spi
- Before going live: ask Postmark for Custom unsubscribe handling, create the broadcast stream, and keep token paths out of the proxy's access logs
- With the real sender and no broadcast stream configured, campaigns cannot be scheduled
- Set `CRM_MESSAGING_POSTMARK_BROADCAST_STREAM` to the approved stream ID and `CRM_PUBLIC_BASE_URL` to the HTTPS address of the app. On that stream, enable Delivery, Bounce and Spam Complaint webhooks at `/api/v1/public/messages/email-events` with the existing Postmark webhook secret. `CRM_CAMPAIGNS_EMAIL_DAILY_LIMIT` overrides the 2000-attempt rolling limit.
- SMS marketing is not available yet, and the SMS sender of ADR 0007 has to be checked against New Zealand's short code rule before go-live
- A business that already has permission from old customers has to record it customer by customer; importing consent from CSV is not part of this sprint
