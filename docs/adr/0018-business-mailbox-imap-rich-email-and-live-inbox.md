# 0018 Business mailbox over IMAP, rich email and a live inbox

- Date: 2026-12-29
- Status: Accepted

## Context

- ADR 0011 planned a personal Microsoft 365 mailbox for every member (Sprint 17, not built). Talking it through with the product owner on 2026-12-29 changed the picture:
  - The businesses are small trades and service companies. Most of them work from one office address (info@, office@), often a Gmail or Google Workspace account, not from one mailbox per salesperson
  - Many members use a personal Microsoft account (Outlook.com). Graph mail would work for them, but Teams meetings need a work account, so the Microsoft path gives a poor calendar
  - Reading Gmail through its API needs a restricted Google scope (`gmail.readonly`, `gmail.modify` or `https://mail.google.com/`). An app used by other organisations must then pass Google's OAuth verification plus a yearly paid security assessment (CASA, Cloud Application Security Assessment, Tier 2) by an approved lab. Until then the app is in testing: at most 100 listed users, an "unverified app" screen and refresh tokens that expire after 7 days. That cannot go to customers
  - The calendar (`calendar.events`) is a sensitive scope, not restricted: it needs the free verification only
  - Options for the business mailbox that were weighed:
    - Gmail forwarding to the inbox address plus `gmail.send`: no restricted scope, but no mail written in Gmail itself, no read state, and a forwarding set-up with a confirmation code
    - IMAP and SMTP with an app password (chosen): the business's admin creates a 16-character app password in their Google account (2-Step Verification must be on) and enters it once. The CRM can read the inbox and the Sent folder, set read flags and send, with no Google review. The price: the CRM holds a password with full control of the mailbox; changing the Google password revokes it; Google is moving away from app passwords and many Google Workspace domains no longer allow them
    - The Gmail API with `gmail.modify`: the same reach without a stored password, but the CASA assessment above. It stays the way forward if app passwords go away
  - ADR 0007 ruled IMAP out because Microsoft and Google no longer accept the ordinary mailbox password and because every member would have had to set it up. Both change here: an app password is not the ordinary password, and one admin sets up one mailbox for the whole business
- The shared inbox of ADR 0007 already gives every business an inbox address (`<inbox key>@<inbound domain>`, received through Postmark) and ADR 0011 already turned it into conversations with Assigned to me, Shared, linking and "Create lead"
- Decided with the product owner on 2026-12-29:
  - One business mailbox per business, used by all members; every member signs with their own signature
  - The business mailbox is connected with IMAP and SMTP and an app password; no history is imported; mail written in Gmail itself is read from the Sent folder and shown in its conversation; reading a message in the CRM marks it read in the mailbox (one way only)
  - Whether a customer opened an email is not tracked (no tracking pixels, no read receipts: unreliable, and personal information collected without the person knowing)
  - Google Calendar with Meet links next to Outlook
  - Mail to the business mailbox stays in the inbox only. It does not feed the pool; an enquiry becomes a lead by hand. The pool keeps website forms, platform mail and lead ads
  - The reply box is a rich text editor with templates and attachments; conversations keep showing plain text
  - Signatures may hold pictures, sent as inline attachments
  - New mail shows up at once (pushed) with counts; no desktop notifications
  - HTML cleaning with jsoup
  - Production set-up (inbound domain, Postmark plan) is out of this decision

## Decision

The work is three parts on one branch: 1. the business mailbox, 2. writing email, 3. the live inbox. Part 1 replaces the "Personal mailbox: Microsoft 365 (Sprint 17)" section of ADR 0011; the rest of ADR 0011 stays.

### 1. The business mailbox

#### Connecting

- A member whose role changes the business settings connects the business mailbox on the Inbox settings page: the address, the username (normally the address) and the app password, with the steps to create an app password shown next to the form. The servers come from a preset: Gmail (`imap.gmail.com` port 993 with TLS, `smtp.gmail.com` port 465 with TLS) or Other, where the member enters the IMAP and SMTP host and port of their mail host. Connections are always encrypted (TLS on connect, or STARTTLS that must succeed); a server that offers neither is refused
- Before it saves anything the CRM signs in to IMAP and SMTP once with what was entered; a failure is shown with a short code (wrong password, server not found, no TLS) and nothing is stored. It is one connection per business (`mailbox_connections`)
- The password is stored encrypted with `shared.crypto.TokenCipher` (ADR 0009), never returned by the API, never logged; the form only shows that a password is set. Connecting, replacing the password and disconnecting are written to the audit log (CONNECT, DISCONNECT)
- A server that refuses the password (the Google password was changed, the app password was deleted, an admin turned IMAP off) marks the connection NEEDS_RECONNECT: syncing and sending stop, and the Inbox, the send form and the settings page show a banner until a member enters a new app password
- Microsoft accounts are not offered: Outlook.com and Microsoft 365 no longer accept passwords for IMAP and SMTP. They need Graph and OAuth, later
- Without `crm.integrations.token-key` nobody can connect (INTEGRATION_NOT_CONFIGURED), as for the other integrations. Development uses a real test mailbox or a local mail server; the unit tests need neither

#### Receiving: IMAP

- `MailboxSyncJob` runs every minute for each tenant with an ACTIVE connection (JobRunr, carrying the tenant id; one run per tenant at a time). It signs in, reads the new messages of INBOX and of the Sent folder (found by its IMAP special-use flag `\Sent`, so the language of the mailbox does not matter), and signs out. Spam and other folders are not read
- No history: when the connection is made, the CRM notes each folder's UIDVALIDITY and its highest UID and later reads only what comes after. When UIDVALIDITY changes (the server renumbered the folder), the CRM notes the new highest UID and reads on from there; Message-IDs keep anything from being stored twice
- A message from INBOX goes through the intake of ADR 0007 and ADR 0011 as it is: the rules that drop mail (spam flag, automatic mail, no sender, repeated Message-ID), the threading (reply token, In-Reply-To and References, with the same outside address), otherwise a new Shared conversation. Gmail's own thread id is not used: reading it needs Angus Mail's experimental Gmail provider, and the headers are enough. Text at most 50,000 characters, plain text only, attachments by name only, as now
- Mail from the mailbox's own address in INBOX (a copy to itself) is dropped
- A delivery failure report (a standard bounce, `multipart/report` naming the Message-ID of an email the CRM sent) marks that sent message BOUNCED; the report itself is not stored. Other bounces are dropped as automatic mail
- Reading a message in the CRM marks it read (`\Seen`) in the mailbox too, with the next sync run, so within about a minute (`inbox_messages` keeps the UID and folder it came from). It is one way only: reading in Gmail does not mark anything in the CRM
- Deleting a conversation in the CRM hides it in the CRM only; nothing is deleted in the mailbox
- Delay: new mail shows up within about a minute. IMAP IDLE (a connection kept open per business) can shorten that later

#### Mail written in the mailbox itself

- A message in the Sent folder that the CRM did not send (its Message-ID is not one of `sent_messages`) was written in Gmail or another mail program. It is stored as an outgoing received message (`inbox_messages.direction` OUT), from the mailbox's address to its first To or Cc address that is neither the mailbox nor a member of the business, which is the conversation's outside address. Mail among colleagues only is left out. It is not filed as an activity and nobody is told about it
- It joins a conversation like received mail does (In-Reply-To and References, the same outside address); otherwise it starts a new Shared conversation, so a member who writes to a new customer from Gmail is seen in the CRM too
- In the thread it shows on the business's side, marked "Sent from the mailbox", with no member's name (the CRM does not know who wrote it) and no delivery state. It is not a sent message of ADR 0007: it has no activity of its own while the conversation is unlinked, and once linked it becomes an EMAIL activity like received mail
- Mail to several outside addresses is kept once, under the first To address. Mail only to colleagues or to the mailbox itself is not stored

#### Sending: SMTP

- With an ACTIVE connection every email a member sends (from a record or a conversation, also a quote or an invoice) goes out over SMTP from the business mailbox's address, as `"Member name (Business name)" <info@…>`, without a reply token: replies come to the business mailbox and are read by the sync. Gmail puts it in the Sent folder by itself; on other servers the CRM appends a copy to the Sent folder over IMAP. `sent_messages.sent_via` is MAILBOX; the status is SENT when the SMTP server accepts it, BOUNCED when a bounce report comes back (above); there is no delivered state
- The CRM writes the MIME message itself, with its own Message-ID as ADR 0011 does, plus In-Reply-To and References. The sync recognises it in the Sent folder by that Message-ID and does not store it again. Should a server replace the Message-ID, the sync stores the one it finds on the sent message, so threading still works
- When the connection needs reconnecting, sending is refused (MAILBOX_NEEDS_RECONNECT). Mail is not sent from the platform address instead, because the customer's reply would then miss the business mailbox. A job that meets a refused password marks the message FAILED; it can be sent again after reconnecting
- Without a connection (never connected, or disconnected) the platform address and reply token of ADR 0007 are used, as now. Postmark therefore stays: for those businesses, for the platform sources' mail addresses and for the reply tokens of mail sent before a business connected its mailbox
- The daily email limit of ADR 0007 (500 per business) stays; it is under Gmail's own daily sending limit for a personal account

#### Enquiries to the business mailbox

- Mail to the business mailbox is not a pool enquiry. A new mail starts an unlinked Shared conversation; the member who sees an enquiry uses "Create lead", renamed "Convert to lead", as ADR 0011 built it (one request with the conversation id, the lead may be made for a colleague)
- The form starts with the source the business chose for this (`tenant_settings.inbox_lead_source_id`, set on the Inbox settings page; the migration sets the MANUAL source named "Email" when there is one). It is a manual source: the person wrote to the business, so no privacy notice is needed
- Two members converting the same conversation at once: the second one gets CONFLICT and nothing of theirs is saved, because a conversation is linked once
- Platform sources keep their own mail address (through Postmark): their mail still goes to the Shared list and to the pool. Mail of a platform that can only write to the business mailbox is an ordinary Shared conversation, converted by hand

#### Replies and counts

- Every received message that joins a linked conversation notifies the conversation's owner (REPLY_RECEIVED), not only replies that came through a reply token. A conversation has at most one unread such notification; a newer mail updates it instead of adding one
- The home page shows the number of unlinked Shared conversations to members with the switch "use the inbox", next to the pool count

#### Google Calendar and Meet

- A member connects either Outlook or Google Calendar (one calendar connection at a time; connecting the other one disconnects the first). OAuth as in ADR 0009 (authorisation code with PKCE, tokens encrypted). Scopes: `openid email` and `https://www.googleapis.com/auth/calendar.events`. The calendar connection is the member's own Google account, not the business mailbox
- The Google app registration belongs to the CRM product, like the Microsoft and Xero ones. `calendar.events` is sensitive, so the app needs Google's free verification before customers use it; until then only listed test users can connect and must reconnect every 7 days. No restricted scope is asked for. Without `crm.integrations.google.client-id` and `client-secret` the Local calendar client is used
- Everything ADR 0009 says about writing meetings to the calendar applies, through a Google implementation of `CalendarClient`: create, update and delete events in the primary calendar, invited people as attendees (Google sends the invitations), a gone event (404 or 410) is created again on update and counts as deleted on delete. ADR 0020 adds reading changes made in Google back into the CRM
- A new meeting type, Google Meet (MEET), asks Google for a Meet link (`conferenceData.createRequest` with `hangoutsMeet`), stored in `meetings.join_url`. A Teams meeting gets a link only from an Outlook connection and a Meet meeting only from a Google one; otherwise the meeting has no link, as today without a connection
- `meetings.calendar_provider` records which calendar holds the event, so a member who changes calendar still has the old events deleted from the right place

### 2. Writing email

#### Rich text

- The reply box of a conversation, the email send form and email templates use one rich text editor: Mantine's `@mantine/tiptap` (Tiptap). Tools: bold, italic, underline, strike, bullet and numbered lists, link, alignment, text colour, font size, undo. No headings, tables, raw HTML or pasted styles beyond these
- The server never trusts the HTML. jsoup cleans it with an allow list: `p br strong b em i u s ul ol li a span div`, `a href` only http, https or mailto (with `rel="noopener"`), `style` only after a filter that keeps `color`, `font-size` and `text-align` with plain values (no `url(`), and `img` only for the sender's own signature pictures (below). What is left is stored and sent
- Every email goes out as HTML plus a plain text part, which jsoup derives from the HTML (paragraphs and lines kept, links as "text (address)"). The plain text is what the activity, the conversation thread and the export show: **received and sent mail are still shown as plain text in the CRM** (ADR 0007), so no outside HTML is ever rendered
- Limits: the plain text at most 10,000 characters (was 5000), the cleaned HTML at most 100,000
- jsoup also replaces the hand-written tag stripping of received mail (HTML part used when there is no text part)

#### Templates

- Email templates are rich text (subject plus HTML); SMS templates stay plain text. The migration turns the text of existing email templates into HTML, one paragraph per paragraph, escaped
- The words in braces of ADR 0007 work as before; the values are escaped when they are filled into HTML
- The conversation reply box gets "Insert template", like the send form. The filled template goes into the editor, where the member changes it before sending

#### Signatures

- Each member writes their own signature on a new "My settings" page, opened from the user menu, where the calendar connection and the pause for new enquiries already are (they stay in the menu). A signature belongs to the membership: the same person can sign differently in two businesses
- Rich text like the email, plus at most 2 pictures (PNG or JPG, at most 100 KB each), uploaded on that page and stored with `FileStorage` (ADR 0005). In the stored HTML a picture points to the CRM (`/api/v1/me/signature/images/{id}`), so the editor can show it to its member
- A new email or reply starts with the member's signature under the text. The member sees it in the editor and may change or remove it; what is sent is what the editor holds
- When the email is written, pictures of the sender's signature become inline parts (`Content-ID`, the HTML points to `cid:`), so they show without loading anything from outside and need no public address. Any other picture is removed by the cleaning. Some mail programs also list an inline picture as an attachment

#### Attachments

- The send form and the reply box can attach files, uploaded one by one before sending (`POST /api/v1/messages/attachments`). The rules of ADR 0005 apply to each file: allowed types (no SVG, HTML or programs), the format check, at most 20 MB a file. One email takes at most 10 files and 10 MB together, quote or invoice PDF included (the Postmark and Gmail limits are checked when this is built and the lower one used)
- The files are stored with `FileStorage` and listed in `message_attachments`. Sending names the uploads, which must be the member's own, not yet sent and less than a day old. An upload that is never sent is removed after a day by a clean-up job
- A sent email shows its attachments in the thread and on its activity, downloadable by whoever may open the record, sent like ADR 0005 downloads (`attachment`, `nosniff`, a CSP that allows nothing)
- Received attachments are still not kept (ADR 0005, virus scanning)

### 3. The live inbox

- The browser keeps one Server-Sent Events stream open, `GET /api/v1/inbox/events`, using Spring MVC's `SseEmitter` (no new dependency). The session cookie proves the member, as for every request
- An event says only what changed, never who wrote or what: `{ "type": "MESSAGE", "conversationId": … }` for a new received message, `{ "type": "CHANGED" }` for read, linked or deleted conversations. The browser then reloads the counts and the open list through the normal endpoints, which apply the visibility rules of ADR 0011. So the stream carries no personal information and needs no rules of its own
- Events go, after the commit, to the members of the tenant with the switch "use the inbox" and to the owner of a linked conversation. Sending one too many costs only a reload
- For a MESSAGE event the browser fetches the conversation and, when the member may read it and is not looking at it, shows an in-page notification ("New email from Jane Smith: Kitchen quote"), which opens the conversation. No browser desktop notifications
- The menu shows the unread count, the browser tab title starts with it ("(3) …"), and the summary gives unread for Assigned to me and Shared and the number of unlinked Shared conversations
- The emitters live in memory, per member, at most 5 per member (several tabs). The server sends a comment every 25 seconds so proxies keep the stream, sets `X-Accel-Buffering: no` so nginx passes events at once, and closes a stream after 5 minutes, so a changed role or a removed member stops getting events soon; the browser reconnects (EventSource does by itself) and stops when the session is gone (401). Signing out closes the member's streams
- The 60-second refresh of the counts stays as a fall-back while the stream is down

## Consequences

- **The CRM holds a password with full control of each connected mailbox.** It is encrypted with the key of `crm.integrations.token-key`, so a leaked database or backup alone does not reveal it; whoever gets the running server and its environment gets both. The settings page says plainly what the password allows, and the business can revoke it at any time in its Google account
- **App passwords may stop working.** Google has been closing password access step by step, and many Google Workspace domains already block it, so some businesses cannot connect at all. If Google closes it for personal accounts too, the way forward is the Gmail API with `gmail.modify` and the CASA assessment; the stored mail, the conversations and the sending code stay, only how the CRM signs in and reads changes
- ADR 0007's reason against IMAP is answered for this case only: one admin sets up one mailbox per business, with an app password. Personal mailboxes per member are still not planned
- Members' personal mail never reaches the CRM: the business mailbox holds business mail. The Sprint 17 rules of ADR 0011 for personal mailboxes (colleague mail, deleting a member's mail on disconnect) are not needed. `Mailbox.PERSONAL` and the V18 columns planned for it are not built
- All mail of the business mailbox's INBOX from the moment of connecting is copied into the CRM, also mail that has nothing to do with customers (suppliers, banks, newsletters that pass the automatic-mail rules). It is business mail, seen by members with "use the inbox", and can be deleted in the CRM. It is part of access and purge of a person by sender email (or recipient email for mail written in the mailbox), like other inbox mail
- Mail written in Gmail itself shows in its conversation but without the member who wrote it
- The sync costs one IMAP sign-in per connected business per minute. A slow or unreachable mail server only delays that business; each run has a time limit and a failure is retried at the next run
- New dependencies: `@mantine/tiptap` with `@tiptap/react`, `@tiptap/pm`, `@tiptap/starter-kit` and the extensions for link, underline, text align, text style and colour (web); `org.jsoup:jsoup` (api); `spring-boot-starter-mail` (api: Jakarta Mail with Eclipse Angus Mail, for IMAP and SMTP, so the CRM writes no mail protocol code itself). Explained to and accepted by the product owner on 2026-12-29
- Sent email is now HTML. What a member writes still reaches the CRM's own pages only as plain text, and the editor reads stored HTML through Tiptap's schema, which drops anything it does not know
- Message text, attachments and signatures are personal information. Sent attachments follow their customer for export and purge (files removed from disk with their rows); signatures belong to the member and leave with the membership. Nothing of a message is logged, as before
- The business's mail host (Google or another) already holds the business's mail; the CRM adds nothing there except the copy in the Sent folder. Google Calendar receives the title, place, note and attendees of meetings, as Microsoft does. The settings pages say so before connecting, and the business's privacy statement has to mention it
- No open or click tracking, as in ADR 0007: whether a customer read an email is not known
- The live inbox keeps a connection open per tab. With one api instance (ADR 0016) the in-memory emitters are enough; more instances would need PostgreSQL LISTEN/NOTIFY or similar to reach every member
- Not covered: a Microsoft 365 or Outlook.com business mailbox (Graph and OAuth, later), personal mailboxes, the Gmail API, history import, read state from the mailbox to the CRM, IMAP IDLE, received HTML shown as HTML, received attachments, attaching files already on a record, desktop notifications
