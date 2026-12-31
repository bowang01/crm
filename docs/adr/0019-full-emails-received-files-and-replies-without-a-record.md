# 0019 Full emails, received files and replies without a record

- Date: 2026-12-30
- Status: Accepted
- Changes: ADR 0005 (received files are kept), ADR 0011 (a reply no longer needs a record), ADR 0018 (conversations show the email's own layout)

## Context

Testing the inbox of ADR 0018 showed three gaps:

- A conversation showed only the plain text the server kept. Tables, pictures and the sender's layout were lost, and attachments could not be opened: received files were kept as names only (ADR 0007), and the files of sent mail were not listed in the thread
- Mail from somebody unknown could not be answered until the conversation was linked to a record (ADR 0011: every sent message needs a customer and an activity). In practice a member converts an enquiry to a lead only after a first exchange, so the first answer had to be written outside the CRM
- (A bug, fixed with this work: the size check of a reply's attachments broke every email send)

Decided with the product owner on 2026-12-30:

- Keep the chat layout, but show every email in full, in its own layout
- Keep received files with the rules of ADR 0005, without a virus scan; download only, with a preview for pictures and PDFs
- A reply to somebody unknown stays in the Shared inbox and anybody who uses the inbox can answer. When the conversation is linked later, the earlier mail goes with it

## Decision

### The whole email

- The HTML part of received mail is kept, cleaned on the server with jsoup (`EmailHtml.cleanReceived`), in `inbox_messages.body_html`. The allow list is wider than for mail written in the CRM: tables and their layout attributes, `font`, `center`, headings, quotes, pictures; `style` keeps layout properties only, and never `url(`, `expression` or `var`. Scripts, style blocks, forms, frames, objects, `meta`, `link`, `base` and every `on*` attribute are dropped. Links are http, https or mailto and open in a new tab; pictures are http, https or `cid:`. HTML over 500,000 characters after cleaning is not kept and the text is shown instead
- A thread only says whether a message has HTML (`hasHtml`); the page loads the HTML of each message on its own (`GET /api/v1/inbox/conversations/{id}/messages/{messageId}/html`), so a thread of 200 messages stays small. Sent mail shows its own HTML the same way
- The page shows the HTML in an iframe with `sandbox="allow-same-origin allow-popups allow-popups-to-escape-sandbox"` and `srcdoc`. Without `allow-scripts` nothing in the mail can run; same origin only lets the page read the frame's height. The frame's own Content-Security-Policy (`default-src 'none'; style-src 'unsafe-inline'; img-src 'self' data:; form-action 'none'`) is a second wall
- Pictures from the sender's server are blocked until the reader clicks "Show pictures" (then `img-src` adds `https:`): such pictures tell the sender when and where the mail was opened. This follows ADR 0018, which tracks no opening either. The frame sends no Referer
- Of the CRM itself a mail may load only its own parts: `img-src` names the attachment path, and pictures pointing at any other CRM address are removed before the mail is shown, so a mail cannot make the reader's browser call the API
- Sent HTML is shown without its signature pictures: those are served to their owner only and may be deleted since
- `cid:` pictures point at the stored inline part (`/api/v1/inbox/attachments/{id}/content?inline=true`); a `cid:` picture whose part was not kept is removed

### Received files

- The files of received mail, and pictures with a Content-ID, are kept with ADR 0005's checks (allowed types, the content must look like its type, at most 20 MB a file) in `inbox_attachments`, in the transaction that stores the message. At most 20 files and 25 MB a mail; the rest, and files the checks refuse, are kept as names in `attachment_names`, which keeps its meaning: "not kept"
- There is no virus scan, as for uploads (ADR 0005). Files are only downloaded (`Content-Disposition: attachment`, `nosniff`, a sandbox CSP); pictures and PDFs may be shown inline (`?inline=true`) for the preview
- Access follows the conversation: whoever may read it may read its files. The same holds for the files of a sent message without a record (below)
- The privacy export lists the files of the person's mail; the purge deletes them with their content. A deleted conversation keeps its files, as other soft deletes do

### Replies without a record

- A reply in an unlinked Shared conversation is sent without a customer, lead or project: `sent_messages.customer_id` and `activity_id` may be null, but only together, and only for an email in a conversation. It needs the inbox switch; quotes and invoices are sent from their record only. The daily limit, the route (business mailbox or platform) and attachments work as for other mail
- A conversation in a member's assigned list must be linked first, as before: the reply goes out from the record it belongs to
- A conversation an open pool enquiry came from cannot be answered before the enquiry is taken (CONFLICT): the member who takes it answers. Messaging asks the inbox through `messaging.spi.UnlinkedReplyGuard`, because messaging may not read the pool
- A colleague who links the conversation while a reply is written makes the send fail with CONFLICT; the page reloads and replies from the record
- Templates fill without a record: the person's name is the conversation's outside name, the record's words stay empty
- Linking the conversation (Link or Convert to lead) files the earlier replies on the record: each becomes an EMAIL activity of the member who sent it, dated when it was sent, and the message gets the record. Received mail was already filed this way (ADR 0011)
- The privacy export and purge also cover replies without a record, found by the address they went to or by their conversation with the person (so a corrected email still finds them)

## Consequences

- Mail with files takes more storage. 25 MB a mail and the type checks keep it bounded; files stay until a privacy purge
- A member sees the sender's layout, but a broken or odd layout is the sender's. Blocked pictures show as empty spaces until allowed
- An answer to an unknown sender is not on any record until the conversation is linked; the Shared inbox is where it is found
- Still open: a virus scan for received files, Gmail API instead of IMAP (ADR 0018)
