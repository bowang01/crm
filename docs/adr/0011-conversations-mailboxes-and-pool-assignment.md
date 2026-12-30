# 0011 Conversations, personal mailboxes and pool assignment

- Date: 2026-12-22
- Status: Proposed. The personal mailbox section is replaced by ADR 0018

## Context

- ADR 0007 gave each business one shared inbox address. A member forwards mail there by hand, and the inbox is a list of single messages: each one is saved to a record on its own, and a reply opens a separate send form on that record. Mail to a platform source's address becomes a pool enquiry and is not kept in the inbox
- ADR 0006 lets a member take a pool enquiry by filling in the new-lead form. Nobody is given an enquiry automatically
- Salespeople work from their own work mailbox. Customers reply to that address, and new customers write to it. Forwarding every mail to the shared address does not happen in practice
- The wanted flow (agreed with the product owner on 2026-12-22):
  - Mail to a salesperson's work mailbox appears in that salesperson's personal inbox. A reply to an existing lead joins its conversation; a new enquiry becomes a lead when the salesperson clicks "Create lead", owned by them
  - Mail to a platform source's address is kept in the shared inbox and also becomes a pool enquiry linked to it. The source either assigns it at once to a chosen member, or leaves it in the pool for a member to claim
  - Assigning or claiming creates the lead with its owner, marks the enquiry taken and links the mail's conversation to the lead, in one step and only once
  - The lead's timeline holds the original mail and everything after it; the conversation also shows in the owner's inbox under "Assigned to me". Handing the lead over moves the conversation with it
- Decided with the product owner on 2026-12-22: Microsoft 365 mailboxes only (Gmail later); mail between colleagues of the business is not synced; a member with a connected mailbox sends from their own address; attachments are still not kept (virus scanning, ADR 0005, comes first)

## Decision

The work is split over two sprints. Sprint 16 needs no outside approval: conversations, the chat view with an inline reply, platform mail in the shared inbox, claiming and automatic assignment. Sprint 17 adds the Microsoft 365 mailbox.

### Conversations

- A conversation is one exchange of email between the business and one outside address. It has a mailbox (SHARED: the business's inbox address and the platform addresses; PERSONAL: one member's connected mailbox, Sprint 17), the outside address and name, a subject, the time of its last message, and once linked a customer, lead or project and an owner
- Every email belongs to exactly one conversation: received mail (inbox_messages) and sent email (sent_messages with channel EMAIL). SMS stays outside conversations (one-way, ADR 0007)
- A received message joins a conversation, in this order:
  1. its recipient is the `reply+<token>` address of a sent message: that message's conversation (as ADR 0007 filed it on the record)
  2. its `In-Reply-To` or `References` header names the Message-ID of a message already in a conversation of the same mailbox and the same outside address: that conversation
  3. personal mailbox only (Sprint 17): Microsoft's conversation id matches one of the member's conversations with the same outside address
  4. otherwise it starts a new conversation
- Mail is never joined by subject or by sender alone: two jobs of the same customer stay two conversations. A member who sees that a new mail belongs to an existing lead links its conversation to that lead; a lead may have several conversations
- An email sent from a record page starts a new conversation on that record. A reply written in a conversation joins it
- Each sent email gets its own Message-ID header, stored, so that step 2 works also when a customer's mail program drops the reply token. With Postmark the CRM sets the Message-ID header itself (checked against the Postmark API when this is built)

### Linking and assignment

- Linking a conversation to a customer, lead or project replaces "save to a record" of ADR 0007: every received message in it becomes an EMAIL activity on that record, now and as later mail arrives. Linking needs access to the record, as saving did. A conversation is linked once; moving it to another record is a correction for later
- The owner of a linked conversation is the owner of its lead, otherwise of its project, otherwise of its customer (an Enquiry only customer has none). Handing the record over moves the conversation (sales.spi.HandOverListener, like tasks and meetings); winning a lead moves its conversations to the project like the rest of its work
- Who sees what:
  - an unlinked conversation of the shared mailbox: every member with the switch "use the inbox", as in ADR 0007
  - an unlinked conversation of a personal mailbox: only the member whose mailbox it is. Not even an admin reads another member's mailbox in the CRM
  - a linked conversation: whoever may open its record (access scope); others with the switch see that it exists and where it was saved, not what it says (ADR 0007)
- The inbox has three lists: Assigned to me (linked conversations the member owns, from any mailbox), My mailbox (Sprint 17) and Shared (shared mailbox, for members with the switch). The filters of ADR 0007 (unread, unknown sender) stay. Read state is per message: shared by everybody for the shared mailbox, the member's own for a personal one

### Chat view and inline reply

- A conversation opens as a thread: received mail on one side, sent mail on the other, oldest at the top, each with its time and, for sent mail, its delivery state. Text stays plain text (ADR 0007)
- Under the thread is a reply box. Replying needs a linked conversation, because every sent message has a customer (ADR 0007); an unlinked one shows "Link to a record" and "Create lead" instead. The subject is "Re: " and the conversation's subject. The full send form (templates, quote PDF) stays one click away

### Pool: platform mail, claiming and automatic assignment

- Mail to a platform source's address is stored as a received message in a new shared conversation and the pool enquiry links to it, so the pool shows the original mail. The conversation shows in the Shared list as "In the pool". A repeated delivery of the same mail is dropped before either is written (Message-ID, ADR 0007), so one mail gives one enquiry. Website forms and the JSON address have no mail and no conversation
- A pool source (WEBSITE or PLATFORM) has an assignment mode:
  - MANUAL (default): the enquiry waits in the pool
  - AUTO: a chosen member, and a default enquiry type, must be set (the type is optional since ADR 0012). When the enquiry arrives the lead is made for that member at once, unless the member is inactive or has paused new enquiries: then it waits in the pool like a manual one. It is not retried later
- A member can pause new enquiries for themselves (tenant_memberships.accepting_work); members who manage members can pause anybody. Pausing changes only automatic assignment, nothing already assigned
- Claiming is one click in the pool for a member with the switch "use the pool". The lead is made for the claiming member, with the lead's matching rules for the customer (email, then phone). Its name is the mail's subject or the enquiry's detail, else "Enquiry from" and the person's name; its enquiry type is the enquiry's, else the source's default. When neither exists, claiming opens the new-lead form of ADR 0006, which stays for members who want to change the details first (since ADR 0012 such a lead simply has no type, and every enquiry can be claimed)
- Automatic assignment and claiming do the same work in one transaction: create the lead (and customer) with its owner, mark the enquiry TAKEN with the lead, link the conversation to the lead (so it becomes the owner's, under Assigned to me), file its messages as activities. The enquiry row is locked first; a second claim gets CONFLICT. An automatic assignment notifies the member (RECORD_ASSIGNED), because nobody made the lead in front of them
- The automatic step runs without a session, inside the tenant of the source (tenancy.spi.TenantWorkService), as the assigned member (tenancy.spi.ActingMemberService, a new reviewed entry point next to ADR 0010's)

### Personal mailbox: Microsoft 365 (Sprint 17)

Replaced by docs/adr/0018-business-mailbox-imap-rich-email-and-live-inbox.md (2026-12-29): one business mailbox connected over IMAP and SMTP, used by all members, instead of a personal Microsoft 365 mailbox per member. This section was not built; it stays as the record of what was planned.

- The member's Microsoft connection of ADR 0009 is widened: scopes `Mail.Read` and `Mail.Send` are added to `offline_access`, `Calendars.ReadWrite` and `User.Read`. The member turns mail on in the same dialog; an existing connection must be reconnected to give the new consent. Organisations that need an administrator to approve the app must approve the new scopes too
- Only the Inbox folder is read (not Junk, Sent or other folders), from the moment mail is turned on; older mail is not imported. A JobRunr job per tenant (every minute, like the calendar sync) reads changes with Microsoft Graph's delta query on the Inbox folder and stores the delta link per connection. Graph change notifications (webhooks) can replace the polling later
- Not stored: mail from an address on the domain of the member's own mailbox, or from the email of any member of the business (colleagues); automatic mail (the rules of ADR 0007: Auto-Submitted, Precedence bulk or junk); mail without a sender. The text is stored as plain text, at most 50,000 characters, attachments by name only, as for the shared inbox
- Sending: when the member has mail turned on and the connection is ACTIVE, email they send (from a record or a conversation) goes out through Graph `sendMail` from their own address and is saved to their Sent Items. Replies then arrive in their mailbox and join the conversation by headers or Microsoft's conversation id. Without a connected mailbox the platform address and reply token of ADR 0007 are used. A message sent through Graph is SENT when Microsoft accepts it; there is no delivery or bounce news
- Turning mail off, disconnecting, or deactivating the member stops the sync and deletes the member's unlinked personal conversations and their messages. Linked ones stay with their record, like any activity
- Gmail is not part of this: reading Gmail needs a restricted Google scope and Google's security assessment

## Consequences

- Received mail can now carry personal information of people who never asked the business for anything (a salesperson's private correspondence). Only the Inbox folder, and no colleague mail, is synced; unlinked personal mail is visible to its owner only and is deleted when the mailbox is disconnected. Mail stays part of access, correction and purge of a person, found by sender email (docs/domain-model.md)
- Existing data is moved by the migration: each received message gets a conversation (a reply joins the conversation of the message it answers), each sent email gets one, and saved messages become linked conversations with the owner of their record. Nothing is lost; the inbox keeps working while the new screens are built
- One-click claiming uses the matching rules of leads. A person with an email of a known customer becomes that customer's lead without anyone checking the details first; the new-lead form stays available for that
- Automatic assignment depends on the member being set up correctly; an enquiry that cannot be assigned waits silently in the pool (the home page count still shows it)
- Microsoft's polling adds about one Graph call per connected member per minute. Microsoft's throttling limits are far above that, but the job must back off on 429
- Business-owned sending domains (ADR 0007) are less needed: members with a mailbox send from their own address
- Not covered: Gmail, Microsoft shared mailboxes, attachments, HTML mail, moving a linked conversation, two-way SMS, history import
