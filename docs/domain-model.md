# Domain model

Tables and columns: docs/database-schema.md. This file holds only the business rules. Why the model looks like this: docs/adr/0002-domain-model.md.

Names are written as a user reads them. Fixed values are upper case in code, API and database, e.g. Disqualified is DISQUALIFIED. Stages, statuses, roles, sources and enquiry types that a tenant sets up are rows of their own tables, referenced by id.

## Relations

- Tenant 1—N everything below (each customer business is a tenant)
- User N—N Tenant through TenantMembership, which holds the role and team
- Customer 1—N Lead, 1—N Project
- Lead 0..1—1 Project: winning a lead creates its project
- Quote, Activity, Task, Meeting and File belong to a customer, and optionally to one of its leads or projects
- User N—1 Team within each tenant. When a user changes team, team_id on the records they own changes with them

## Customers

- A customer is always one person. Company name is an optional detail
- Everybody the business knows is a customer, from any source, also somebody who only asked something
- A customer without an owner is shown as Enquiry only. Every member of the tenant can open it and follow up
- The first lead or project of an Enquiry only customer makes it a customer: it gets the owner and team of that lead or project and the "new customer" status of the tenant
- A customer added by hand with an owner also starts with the "new customer" status
- Winning a lead moves the customer to the "won customer" status. Other status changes are made by hand
- Returned and Resurrected are labels worked out from earlier leads, never stored:
  - Returned: an earlier lead of the same person was won, and all those projects are completed
  - Resurrected: no earlier lead was won, but one was lost
  - The tenant chooses which of the two labels are shown
- The same person is matched by email (case ignored), or by phone (digits only) when one of the two has no email. A new lead for a known person uses the existing customer instead of adding one
- A known customer keeps its details. Only an empty company name is filled from the new lead
- The source of a customer is optional (ADR 0012). Without one the data counts as given by the person, so no privacy notice is needed. Once set it cannot change

## Leads

- A lead is an enquiry for one job, from the first contact to Won, Lost or Disqualified. It always belongs to a customer
- A lead keeps the person's name, company, phone and email as they were given. Changing the customer does not change its leads
- A lead names the job (project name), the enquiry type, a description, the site address and the wanted date. These move on to the project when it is won. Only the name is required: the enquiry type may be added later or stay empty (ADR 0012)
- The owner is chosen when the lead is created, within the role's "create leads for" reach. Somebody else than the creator gets a notification
- The source of a lead is optional, as for customers (ADR 0012). Once set it cannot change. A lead from the pool always has the enquiry's source

### Stages

- The tenant sets up the open stages in order. A new lead starts at the first one
- Won, Lost and Disqualified always exist and close the lead
- A stage can need a quote: a lead can only reach it when it has a quote
- Normal moves:
  - To the next open stage
  - From any open stage to Won
  - Closing: to Lost when the lead has a quote, otherwise to Disqualified. Both need a reason
- A lead has a quote when it has an amount: quotes set the amount, and winning sets the agreed amount
- Sending the first quote moves the lead to the first stage that needs a quote, if it is still before it
- A closed lead cannot be edited
- Correction (role switch "correct"): any other stage, including reopening a Lost or Disqualified lead. Closing needs a reason. Stages that need a quote, and Lost, are only offered when the lead has a quote. A won lead cannot be corrected, because its project exists
- Every stage change is stored in the stage history with the amount at that moment, the reason and whether it was a correction. A correction also goes to the audit log

### Winning

Winning a lead does all of this in one transaction:

- Sets the agreed amount (excluding GST) and the stage Won. Any open lead can be won; it needs no quote, and the agreed amount may differ from the latest quote
- Creates the project with the lead's name, enquiry type, description, site address and amount. The project belongs to the owner of the lead, also when a colleague owns the customer
- Moves the customer to the "won customer" status
- Links the lead's activities, tasks, meetings, quotes and files to the project as well

## Pool (phase 2, Sprint 11)

- The pool holds enquiries that arrived by themselves and that nobody has taken yet: a website form or a third-party platform sends them to the CRM through the intake address of a lead source of kind Website or Platform (docs/adr/0006-pool-intake.md)
- An enquiry holds only what was sent: the person's name, company, phone, email, a message, the enquiry type when it names one of the tenant's types, the source and a detail (e.g. the page). It is not matched to a customer and creates no customer. A source with "collected by somebody else" starts the enquiry as Notice needed (PENDING), otherwise NOT_REQUIRED
- An enquiry needs a name, and an email or a phone. Others are refused with a validation error. A hidden source or a wrong key is refused as unknown
- Status: Open, Taken or Discarded. Only Open enquiries are in the pool. Taking and discarding are final
- Members whose role has the switch "use the pool" (and admins) see every open enquiry of the tenant, whatever their access scope, because nobody owns it yet
- Creating a lead from an enquiry (the new-lead page opened with it) prefills the form. Saving the lead matches or adds the customer by the rules of leads, marks the enquiry Taken with the lead, and carries the source, its detail and the privacy notice over. Another member who took or discarded it first makes the save fail with CONFLICT. The member may change the prefilled values, but not the source
- Discarding (spam, wrong number, duplicate) hides the enquiry for good; it goes to the audit log without personal values
- A hidden field in the form that people never see (honeypot) is filled only by robots: such a submission is answered as accepted and thrown away. Intake is also rate limited per source key and per IP address
- Every open enquiry counts on the home page for members who may use the pool
- Claiming and automatic assignment (Sprint 16, docs/adr/0011-conversations-mailboxes-and-pool-assignment.md):
  - A member claims an enquiry with its one button in the pool, "Convert to lead": it opens the new-lead form filled from the enquiry, the member checks or changes the details and saves, and the lead is theirs. Every open enquiry can be converted. (The one-click endpoint `POST /api/v1/leads/from-pool/{enquiryId}` stays in the API but the app no longer uses it: it makes the lead for the claiming member, the customer matched or added by the rules of leads, named after the mail's subject or the enquiry's detail, else "Enquiry from" and the person's name, with the enquiry's type, else the source's default, else none)
  - A Website or Platform source assigns MANUAL (default: the enquiry waits in the pool) or AUTO: to a chosen member, who is required. A default enquiry type is optional for both. On arrival the lead is made for that member at once and they get a RECORD_ASSIGNED notification, unless the member is inactive or has paused new enquiries: then it waits in the pool. It is not tried again later
  - Both do in one step: create the lead with its owner, mark the enquiry Taken with the lead, link the enquiry's conversation (platform mail) to the lead. An enquiry is taken once; a second claim fails with CONFLICT
  - The pool shows the text of a platform enquiry's mail in its message; the mail itself stays in the shared inbox, marked "In the pool"
- Lead ads (docs/adr/0013-lead-ad-intake.md): Google Ads lead forms and Meta lead ads (Facebook and Instagram) deliver their leads to the pool of a Platform source:
  - Google: the business enters the CRM's Google webhook URL and the source's key in the lead form. Meta: an admin connects Facebook in the settings and chooses, for each of their Pages, the platform source whose pool gets its Facebook leads and the one that gets its Instagram leads (or none)
  - The platform collected the details, so a lead is not refused for its form: a lead without a name is named after its email or phone, an email that does not look like one is kept in the message, and the other answers of the form go into the message as "question: answer". A lead with neither an email nor a phone is not taken in
  - A platform may deliver a lead more than once: each source stores a lead once (the platform's id of the lead), also after it was discarded
  - The detail says only where it came from: Google Ads, Facebook or Instagram (the source already names the form's business). Test leads sent from Google Ads are stored as "Google Ads (test)", so a business can check the connection and then discard them
  - Platform sources always need the privacy notice, so lead ad enquiries start as Notice needed; assignment works as for other enquiries of the source
- An enquiry is personal information of someone who may not be a customer: access, correction and purge of a person (see Privacy requests) include the enquiries with the customer's email (case ignored) or phone (digits only), and the enquiries taken into the customer's leads

## Email, SMS and the inbox (phase 2, Sprint 12)

Design: docs/adr/0007-email-sms-and-inbox.md.

### Sending

- A member sends an email or an SMS to one recipient from the page of a customer, lead or project, or emails a quote (with its PDF) from the quote. The message belongs to that customer, and to the lead or project when sent from one. Whoever may open the record may send from it; the message is visible to whoever may open the record
- The recipient is filled from the record (the customer's, or the lead's, email or phone) and may be changed. Email needs a valid address; SMS a phone number that can be turned into an international number (NZ numbers: 02x, 03, 04, 06, 07, 09, +64)
- Sending saves an EMAIL or SMS activity on the record right away, with the text as sent, and a message with a status: Queued, Sent, Delivered, Failed or Bounced. The activity shows the status. A Failed or Bounced message can be sent again as a new message; it is never retried by itself once it is Failed
- Templates: email (name, subject, rich text since ADR 0018) and SMS (name, text). Words in braces are filled for the record: {name} (first name of the person), {project} (lead or project name, or empty), {amount} (the quote or lead amount excluding GST, or empty), {me} (the sender's name), {business} (the business name). The member sees and may change the filled text before sending. Names are unique per kind, case ignored. Members whose role changes the business settings manage templates; everybody who may send can use them
- An email's text may be at most 10,000 characters (ADR 0018; it was 5000), an SMS at most 1000. A business may write 100 SMS in any 24 hours; more are refused with TOO_MANY_REQUESTS
- A business may write 500 emails in any 24 hours (SMS 100); more are refused with TOO_MANY_REQUESTS. The address is free text, not tied to the record's contact, because people write to partners and to a customer's other address
- Sent messages are a record of what was sent: a correction of the person's email does not rewrite where they went (access and purge include them). Received mail takes the corrected sender email
- Only one-to-one messages to a customer a member chose. Bulk sending is done by campaigns only
- The text of a message is personal information: access, correction and purge of a person include the messages of the customer; they are not logged

### Inbox

- Each business has an inbox address (shown in the settings, replaceable). Mail sent to it appears in the inbox: an enquiry that somebody forwarded, a customer who wrote to the address, a reply that lost its token
- A reply to a message the CRM sent (it arrives at the address of that message) is saved as an EMAIL activity on the record of the original message at once, and the member who sent the original gets a notification. It shows in the inbox as already saved. Only the person the message was sent to can answer into the record: the token is in the Reply-To address and travels with a forwarded mail, so a reply from any other address, or one for a record that is gone, waits in the inbox unfiled
- A source of kind Platform also has a mail address. Mail sent to it creates a pool enquiry of that source (same rules as the website form: needs a name and an email or phone; privacy notice status from the source). The mail is kept in the shared inbox, marked "In the pool" until the enquiry is taken (ADR 0011). If the name or the address cannot be found, the message goes to the inbox
- Members whose role has the switch "use the inbox", and admins, see all inbox messages whatever their access scope, because nobody owns them. Each message shows who the sender is when the sender's email is one of a customer or an open or closed lead the member may open; for a record the member cannot open it says only that the address is known to the business
- A member can: save the message to a customer, lead or project they may open (it becomes an EMAIL activity there and the message is marked saved, by whom and when); create a lead from it (the new-lead page with the sender prefilled, the message saved to the lead afterwards); reply (the send form of the record it was saved to); delete it. A message is saved once
- A message saved to a record follows that record: its text is shown only to whoever may open the record (others see that it is saved, not what it says)
- Text only: the text is shown as plain text; the HTML part is never shown. Attachments are not kept (the message shows how many there were)
- Read or unread is shared by everybody with the switch; opening a message marks it read. The menu shows the number unread
- Messages marked as spam by the provider, automatic mail (out-of-office, bounces), mail without a sender and repeated deliveries of the same mail are dropped. Mail to an address that matches nobody is dropped
- The messages of a person are found by sender email (case ignored); access, correction and purge of that person include them (correction replaces the old email on them; purge deletes them)

### Conversations (Sprint 16)

Design: docs/adr/0011-conversations-mailboxes-and-pool-assignment.md. These rules replace the single-message rules above where they differ. The personal mailboxes ADR 0011 planned for Sprint 17 are replaced by one business mailbox (next section, ADR 0018).

- A conversation is one exchange of email with one outside address. All conversations are in the Shared mailbox (the inbox address, the business mailbox and the platform addresses). Every email, received or sent, is in exactly one conversation; SMS are not
- Received mail joins a conversation by the reply address of a sent message, then by its In-Reply-To or References header, always with the same outside address; otherwise it starts a new one. Never by subject or sender alone. An email sent from a record page starts a new conversation on that record
- Mail to a platform address is kept: it starts a Shared conversation, linked to the pool enquiry it made (shown as "In the pool")
- Linking a conversation to a customer, lead or project they may open (replaces "save"): every received message in it becomes an EMAIL activity there, also later ones. A lead can have several conversations; a conversation is linked once. Creating a lead from a conversation links it to the new lead
- A linked conversation's owner is the owner of its lead, else project, else customer. It moves with the record when it is handed over or won (to the project)
- Visibility: an unlinked conversation, everybody with "use the inbox"; a linked one, whoever may open the record (others with the switch see only that it exists and where it is saved)
- Inbox lists: Assigned to me (linked conversations the member owns) and Shared. Filters unread and unknown sender stay. Read state per message, shared by everybody
- A conversation is shown as a thread (received on one side, sent on the other, oldest first) with a reply box under it. Every email shows in full, in its own layout, with its files; pictures from the sender's server stay hidden until the reader shows them (ADR 0019). The subject of a reply is "Re: " and the conversation's. A linked conversation is answered from its record, and the full send form stays available there. An unlinked Shared conversation can be answered by anybody who uses the inbox: the reply is on no record until the conversation is linked, then it becomes an EMAIL activity of its sender (ADR 0019)
- Files of received mail are kept (allowed types, at most 20 MB a file, 20 files and 25 MB a mail, no virus scan) and only downloaded; pictures and PDFs can be previewed. Files that are not kept are listed by name
- Every received message that joins a linked conversation notifies its owner (REPLY_RECEIVED); a conversation has at most one unread such notification, which a newer mail updates

### Business mailbox (ADR 0018)

Design: docs/adr/0018-business-mailbox-imap-rich-email-and-live-inbox.md.

- A business connects one mailbox, used by all its members (info@, office@): Gmail, or another mail host that offers IMAP and SMTP with encryption. A member whose role changes the business settings connects it with an app password (Gmail: created in the Google account, 2-Step Verification needed), replaces the password and disconnects it. The CRM tries the password before saving it; it is stored encrypted and never shown again. Microsoft mailboxes cannot be connected this way
- When the mail server refuses the password the connection needs reconnecting: nothing is read or sent until a member enters a new app password
- Receiving: about every minute the CRM reads new mail from the mailbox's inbox and treats it like mail to the inbox address (dropped mail, threading, conversations). Only mail that arrives after connecting; no history. Spam and other folders are not read. Mail from the mailbox's own address in the inbox is dropped. A bounce of an email the CRM sent marks it Bounced
- Mail written in Gmail itself is read from the Sent folder and shown in its conversation (or a new Shared one) as "Sent from the mailbox", without a member's name or delivery state. Mail the CRM sent is recognised there and not stored twice. Mail only to colleagues or to the mailbox itself is not stored. Access, correction and purge of a person find such mail by its recipient email, as received mail is found by sender email
- Read state goes one way: opening a message in the CRM marks it read in the mailbox; reading in Gmail changes nothing in the CRM. Deleting in the CRM never deletes in the mailbox
- Sending: with a working connection every email a member sends goes out over SMTP from the business mailbox's address as "Member name (Business name)", without a reply token, and is kept in its Sent folder. Status Sent when the server accepts it, Bounced when a bounce comes back; there is no Delivered. When the connection needs reconnecting, sending email is refused until somebody reconnects (no fall-back to the platform address). Without a connection the platform address of ADR 0007 is used
- Whether a customer opened an email is not tracked
- Mail to the business mailbox is not a pool enquiry. A member who sees an enquiry in Shared uses "Convert to lead" (the lead may be made for a colleague); the form starts with the business's inbox lead source (a manual source, default "Email"). Two members converting the same conversation: the second gets a conflict and nothing of theirs is saved
- Platform mail still goes to the source's own address, into Shared and the pool
- The home page shows members with "use the inbox" the number of unlinked Shared conversations

### Writing email (ADR 0018)

- The send form and the conversation reply box use a rich text editor (bold, italic, underline, strike, lists, link, alignment, colour, font size). The server cleans the HTML to that list before storing or sending it. Every email is sent as HTML plus a plain text version; activities and the export show the plain text, threads the HTML (ADR 0019)
- The plain text of an email may be at most 10,000 characters (was 5000)
- Email templates are rich text; SMS templates stay plain text. A template can be inserted in the reply box as in the send form; the filled template can be changed before sending
- Each member has a signature per business, written on My settings: rich text and at most 2 pictures (PNG or JPG, 100 KB each). It is put under the text of every new email and reply, where the member can change or remove it. Pictures are sent inside the email, not as links
- An email can carry up to 10 attachments, 10 MB together (quote or invoice PDF included), each one following the file rules (types, 20 MB a file). Files are uploaded before sending; an upload never sent is removed after a day. Sent attachments show on the thread and the activity, for whoever may open the record. They are part of the customer's data for access and purge. Received attachments are kept too (ADR 0019, see Conversations above)

### Live inbox (ADR 0018)

- New mail shows up without reloading: the open list and the counts update, and a member who may read the new message and is not looking at it gets an in-page notice with sender and subject that opens it. No desktop notifications
- The menu and the browser tab title show the unread count

## Marketing and campaigns (phase 2, Sprint 13)

Design: docs/adr/0008-campaigns-and-marketing-consent.md.

### Consent

- Marketing consent is kept per customer and channel (email, SMS): Not asked, Subscribed or Unsubscribed. Every change is kept with when, how (by a member, the website form, the unsubscribe page, a spam complaint) and by whom
- Whoever may open a customer can record consent or unsubscribe them
- The website form may send consent for email and for SMS. It goes with the enquiry and is recorded on the customer when a lead is created from it. It changes only Not asked, never Unsubscribed
- Consent covers marketing only. One-to-one messages about somebody's own job (Sprint 12) do not depend on it

### Segments

- A segment is a named rule shared by the business. Who: customers (have had a project), enquiries (never had a project) or everyone
- Conditions, all optional and combined with "and": customer status; when the last project was completed (customers only); when the person first got in touch; lead source; enquiry type of any of their leads or projects; city
- Periods are whole months before today in the tenant's time zone: less than 1, 1 to 3, 3 to 6, 6 to 11, 11 to 12, more than 12
- Deleted customers never match. A segment used by a campaign cannot be deleted

### Campaigns

- Members whose role has the switch "use campaigns" (and admins) work with segments and campaigns. A campaign has an owner; who sees it follows the access scope, and it reaches only customers the owner may open, and Enquiry only customers
- Email only. A recipient must be Subscribed for email and have an email address. Before sending, the screen shows how many match and how many are left out as not asked, unsubscribed or without an address
- Subject and text may use {name} and {business}. The business name, contact details and unsubscribe link are added to every email; the company profile needs contact details before a campaign can be scheduled
- Status: Draft, Scheduled, Paused, Sent. A draft needs a name and a segment. Scheduling needs a subject, a text and a send time in the future. A sent one-time campaign cannot be changed; a repeating campaign stays Scheduled and goes on until paused or moved back to Draft
- Send time is in the tenant's time zone. Repeats are counted from the first send time, so the 31st does not drift. Resuming a repeating campaign goes on at its next time in the future; resuming a one-time campaign whose time has passed needs a new time
- When the segment has a time condition, a person gets the campaign once per completed project or first contact, not at every send
- Pausing a campaign cancels recipients still in the queue. Emails already accepted by the provider remain in recipient history.
- At the daily limit of emails the rest of a send is marked Failed, not sent later
- Unsubscribing through the link stops email marketing at once, for that business only
- Recipients are part of a person's data: access lists what was sent to them, purge removes it

## Quotes

- A quote belongs to a lead or a project, and to its customer. It is made line by line or from a standard quote of the price list
- Amounts are stored excluding GST. GST is the tenant's rate (15%, or 0 when the tenant is not registered); the rate is stored on the quote so old quotes keep it
- Each line's quantity times its unit price is rounded to cents using half-up rounding. The subtotal is the sum of those rounded line totals; GST is calculated on the subtotal and rounded to cents using half-up rounding
- Numbers come from the tenant's quote prefix and counter, and never repeat: numbers already given, also to deleted quotes, are skipped
- A sent quote cannot be changed or deleted on its own. To change the price, send a new quote; the newest quote sets the lead's amount
- A quote is sent on an open lead only. Valid until lies from the issue day up to a year ahead; the issue day is today in the tenant's time zone
- A quote on a lead sets the lead's amount to the quote's total excluding GST
- Status: Sent, Accepted, Declined. A member can record the answer by hand and put it back; recording it by hand does not win or lose the lead
- Online answer (phase 2, Sprint 15; design: docs/adr/0010-delivery-wrap-up.md): every quote has a customer link, a page that shows the quote like its PDF, with the PDF to download. It needs no sign-in. While the quote is Sent and not past its valid-until day (tenant time zone) the customer can accept it (typing their name and ticking a box) or decline it (with an optional reason). The name and the time are kept on the quote. An answer cannot be changed by the customer; a member who puts the status back by hand clears it and the link works again
- When the customer accepts a quote that is on an open lead and is that lead's newest quote, the lead is won at once, as if a member had pressed Win with the quote's total excluding GST (a project is created; the stage history says "Quote accepted online" with no member). Otherwise (lead closed, an older quote, or a quote on a project) only the answer is recorded. The owner of the lead or project is told in both cases (accepted or declined)
- The link is put in the text of an email about the quote and can be copied from the quote. It stops working when the quote, its lead, project or customer is deleted

## Projects

- A project is work for a customer, created by winning a lead or on its own. On its own it belongs to the owner of the customer, whoever creates it
- The tenant sets up the project statuses in order; new projects start at the first. Completed always exists
- A project can move to any status. Moving to Completed sets completed_at; moving away clears it
- On its own a project is for a customer the member may open. The first project of an Enquiry only customer gives that customer an owner (chosen by the creator, within the "create for" reach), who owns the project too. A project on its own does not change the customer status
- A project can be edited at any status. The due date cannot be before the start date
- The board shows Completed only for projects completed in the last 30 days; the list shows all

## Activities, tasks and meetings

- Each one belongs to a customer, and optionally to one of its leads or projects. There is no record without a customer
- Activity types: Call, Visit, Email, SMS, Note
- A task's assignee is its owner. Tasks are Open or Done
- Meetings: Site visit, Teams meeting, Google Meet (ADR 0018) or Phone call, with start, duration, place, invited people and a note. The result of a meeting is saved as an activity and marks the meeting as done
- A note can mention colleagues, who get a notification. Only colleagues who may open the record can be mentioned
- Whoever may open a lead, project or customer also sees what colleagues added to it. Rows of a lead or project follow that lead or project; other rows follow the customer
- A record's page lists what was added to that record itself: a customer page shows only the rows that belong to no lead or project, a won lead's rows also show on its project
- Only whoever wrote an activity, or an admin, changes or deletes it. A task is changed, reassigned or deleted by its assignee, whoever added it, or an admin; whoever may open its record can mark it done or open again. A task is assigned to an active member within the role's "create for" reach
- A meeting is planned until its result is saved: the result becomes an activity on the same record (site visit: visit, phone call: call, Teams meeting and Google Meet: note) and the meeting is done. Only a planned meeting can be changed. Invited people are email addresses; the CRM sends no invitations itself (Outlook or Google does when the meeting is in the owner's calendar, see "Calendar")
- A note can tell colleagues who may open the record under their own access scope; and only they can be given a task on it
- A task's due date is a day in the tenant's time zone; My tasks groups open tasks as overdue, today, the next 7 days, later and no due date

- A task can have a reminder time. When it has passed, the assignee gets a TASK_DUE notification, once; changing the reminder time makes it due again. A reminder cannot be after the due time

## Files and photos

- A file belongs to a customer, and optionally to one of its leads or projects, and follows them for access like an activity: whoever may open the record sees its files. Winning a lead links its files to the project too
- Anyone who may open the record can upload; only whoever uploaded a file, or an admin, can delete it. A file cannot be changed or renamed; upload a new one instead. The one exception: whoever may delete a photo with a thumbnail (JPG, PNG, GIF) can turn or crop it in the browser. The edited copy becomes a new file on the same records, with the same uploader and a new thumbnail, and the original is deleted, so its content stays for the purge. A GIF is saved as a PNG
- Pictures (not HEIC) and PDFs can be viewed in the page; other files are downloaded
- Up to 20 MB a file. Allowed: photos (JPG, PNG, GIF, WebP, HEIC), PDF, Word, Excel, PowerPoint, TXT and CSV. JPG, PNG and GIF get a thumbnail (640 pixels at most), and so does a PDF, of its first page, when it can be drawn (ADR 0021). Where and how files are kept: docs/adr/0005-file-storage.md
- Deleting a file hides it; its content stays on disk until the privacy purge (Sprint 10) removes it
- Photos can show a person: the purge and the export of one person must include the files of their records

## Calendar (Outlook or Google, phase 2)

Design: docs/adr/0009-outlook-calendar-and-xero-invoices.md; Google Calendar and Meet: docs/adr/0018-business-mailbox-imap-rich-email-and-live-inbox.md; reading Google changes back and planning from the home calendar: docs/adr/0020-google-calendar-two-way-sync.md.

- A member can connect their own Microsoft 365 account or their own Google account, one of the two at a time (connecting one disconnects the other). Nobody else can see, use or disconnect that connection. It is not the business mailbox
- A meeting owned by a member with a working connection is written to that member's calendar: planning creates the event, changing updates it, deleting the meeting (or its lead, project or customer) deletes it. Saving the result leaves it
- Outlook: changes made in the calendar are not read back. Google (ADR 0020): within about five minutes, a planned meeting takes the title, time, length, place, note, invited people and Meet link its event was given in Google. Its type never changes. While a change made in the CRM still waits to be written, the CRM's wins. An event deleted in Google deletes its planned meeting; a done meeting stays and only loses its event. Events made in Google alone are not brought in
- A meeting can be planned from the home calendar by clicking a free time, dragging over a range or choosing a day; it still needs a customer, and optionally one of the customer's open leads or unfinished projects
- Invited people become attendees and get the invitation from Outlook or Google
- A Teams meeting gets a Teams link from an Outlook connection, a Google Meet a Meet link from a Google connection, shown on the meeting. Otherwise the meeting has no link. Turning a meeting into another type takes the link away
- Handing a meeting to another member moves the event to the new owner's calendar when they are connected, otherwise the event is deleted
- A meeting that could not be written shows "Not in calendar" and can be retried; it is still a valid meeting. A member without a connection uses meetings as before
- When Microsoft or Google refuses the connection it is marked "Needs reconnect" and nothing more is sent until the member connects again
- Disconnecting removes the stored tokens; events already in the calendar stay

## Checklist and sign-off (phase 2, Sprint 15)

Design: docs/adr/0010-delivery-wrap-up.md.

- A project has one checklist, made when somebody first opens it, from the business's default items (settings; up to 30 items of 200 characters; a new business starts with five). Changing the defaults later does not change existing checklists
- Whoever may open the project adds, renames, removes and ticks items. The list is saved as a whole; another member's change in between is a CONFLICT
- Sign-off: at least one item, every item ticked, the name of the person signing (1–200 characters) and a signature drawn on the screen. The member collects it on their own device in front of the customer. The signature is kept as a PNG file of the project (up to 300 KB; the file rules of "Files and photos" apply). The checklist keeps the name, the time and the member who collected it, and a NOTE activity "Checklist signed off" is saved on the project
- A signed checklist is read-only. The member who collected the signature, or an admin, can reopen it: the signature file is hidden and the sign-off is cleared. Signing and reopening go to the audit log
- A project can be completed without a signed checklist
- The signer's name and signature are personal information: privacy access, correction (the name is not changed: it is what the person wrote) and purge of the customer include them

## Reviews (phase 2, Sprint 15)

- A project has at most one review. It starts when the customer is asked and ends when the customer answers with 1 to 5 stars and an optional comment (2000 characters). An answer is final and cannot be changed by anybody; an admin can delete the review
- Asking: a member who may open the project presses "Ask for a review" (the customer needs an email), or, when the business has turned on "Ask for a review when a project is completed", it happens once when the project first becomes Completed. The email comes from the business and is saved as an EMAIL activity on the project. An unanswered request can be sent again by hand, once in 24 hours
- Nothing is sent automatically to a customer without an email or one who has unsubscribed from marketing; a member asking by hand sees a warning about the latter
- The customer opens the link (no sign-in), sees the business and project name, and answers. The project's owner gets a notification
- Stars and comment show on the project page only. The comment is personal information: privacy access and purge of the customer include reviews; correction does not change it

## Invoices (phase 2)

A business with a Xero connection makes its invoices in Xero, unless it switched new invoices to the CRM in the Invoicing settings; one without makes them in the CRM. Every invoice remembers where it was made; connecting or disconnecting Xero changes nothing for existing invoices. The rules below are for invoices in Xero; the last block says what differs in the CRM.

- A business connects one Xero organisation; only an admin or a role that may manage settings connects or disconnects it
- A member whose role has "create invoices" makes an invoice from a project they may open: one of the project's quotes, or a share of it, fills a form laid out like Xero's, and the member can change the dates, reference, branding theme, tax setting and every line. By default the due date is today plus the tenant's payment days, the reference is the quote's number, and the lines have the default sales account and the quote's GST. The member saves it as a draft in Xero or approves it at once, after a confirmation; everybody who may make invoices may approve. An approved invoice is in the business's accounts and can be voided but not deleted. The CRM never sends an invoice to the customer; that is done in Xero
- The accounts, tax rates, items, branding themes and tracking categories to choose from are those of the business's Xero organisation. The business chooses in the Xero settings which fields the form shows; what is hidden gets its default
- The invoice is in the CRM as soon as it is accepted for sending; until Xero answers it is Creating, and it is Failed when Xero refuses it (the member can retry)
- Amounts are calculated like Xero does: each line is rounded to cents half-up after its discount, and so is the GST of each line (quotes round GST once on the subtotal, so the two can differ by a cent or more). An invoice must come to more than zero. After that Xero is the source of truth: status, number, due date and the amounts paid are copied from Xero every hour (a paid invoice for 60 days more, because a payment can be taken back there). The CRM changes only the status and records payments, both in Xero first
- Status: Creating, Failed, Draft, Submitted, Authorised, Paid, Voided, Deleted (Xero's words). Only Authorised invoices can be overdue
- Status changes in the CRM, for everybody who may make invoices: Draft → Submitted, Authorised or Deleted; Submitted → Authorised, Draft or Deleted; Authorised → Voided when nothing is paid on it. An approved invoice never goes back to Draft. Approving, voiding and deleting ask first
- Payments: a member whose role has "record payments" (new default Admin and Manager) records money received on an Authorised invoice: the amount (at most what is unpaid), the date (not in the future) and the bank account in Xero. When nothing is left to pay it is Paid. A wrong payment is removed in Xero
- When Xero has something else than the member saw, a change or payment is not made; the member is told and sees how the invoice stands in Xero
- Overdue: Authorised, an amount due above zero, and a due date before today in the tenant's time zone. The project's owner gets one INVOICE_OVERDUE notification; moving the due date to the future in Xero allows a new one
- Paid: when Xero says so, which is when the payment is recorded there or from the CRM. The project's owner gets one INVOICE_PAID notification, unless they recorded the payment themselves; an invoice settled by a credit note alone sends none
- Only invoices made from the CRM are listed; the project page shows its invoices with their status and amount due, opens the whole invoice as Xero has it now, and links to the invoice in Xero. The Invoices page lists the invoices of all projects the member may open, in Xero's tabs All, Draft, Awaiting approval, Awaiting payment and Paid
- Deleting or voiding an invoice in the CRM does so in Xero; the row stays in the CRM with that status. A project or customer with an invoice can still be deleted in the CRM (the invoice rows are hidden with them); the invoice in Xero stays
- An invoice is an accounting record: correcting a customer's details in the CRM does not change invoices already made, and the invoices of a quote may come to more than the quote: the form warns the member but does not refuse (failed, voided and deleted invoices do not count). The purge of a person deletes them from the CRM
- The same customer becomes a Xero contact once: found by email, otherwise created. The contact's data in Xero is not updated when the customer changes

Invoices made in the CRM (docs/adr/0014-own-invoices.md):

- Same form, roles, statuses and confirmations, without the Xero-only fields. A business not registered for GST invoices without GST
- A draft can be changed. Approving gives it the next number of the business and copies the business's and the customer's details into it; after that it never changes, only voids
- Approving needs the business's GST number when it is registered, and for a total above $1,000 an email, phone number or address of the customer
- Payments are recorded in the CRM, and one recorded by mistake can be removed; a paid invoice then waits for payment again
- The member emails it to the customer with the PDF attached; approving does not send it
- The purge of a person keeps approved invoices without their links to customer, project and quote. Only admins see them, and those of deleted projects

## Home page and notifications

- The home page figures cover the leads the member may open (their access scope): open quotes (open leads that have a quote, amount excluding GST), won this month (in the tenant's time zone), win rate (won against lost; disqualified leads never count), the open stages with their lead counts and quoted amounts, and a follow-up list: open leads whose expected close date has passed (the oldest date first), then leads still at the first stage (the longest wait first)
- Today's tasks, meetings and the calendar are always the member's own: tasks assigned to them, meetings they hold. The calendar opens on the current month and shows the meetings ahead. Tasks due are the open tasks that are overdue or due today, overdue first; the home page lists the first five and My tasks has all of them. Below them, planned meetings of this week (from Monday) that have ended without a saved result are listed as waiting for a result (the list hides when there are none)
- Notifications are for one member only. Opening one marks it read; all can be marked read at once. A notification about a record the member can no longer open shows no name and no link

## Handing over

- A lead, project or customer can be handed over to another member, with a note, within the role's "hand over to" reach
- The open tasks and planned meetings of the old owner on that record move along. Done work stays with whoever did it
- The record's email conversations always move to the new owner (Sprint 16)
- For a customer, the user can choose to move its open leads and unfinished projects of the old owner too
- A project can be handed over at any status, also when completed. Its invoices and review move along, so the new owner is told when an invoice is overdue or the customer answers
- A customer's owner and team always move together
- The new owner gets a notification, and the handover is saved as a note

## Members, teams and roles

- A member is invited by email (docs/adr/0022-member-invitations.md), by an admin or a member whose role has "manage members", with a role given by the rules of changing a role (below). Somebody who already works for another business keeps the same user. The invitation shows in the members list as Invited, and the person cannot be chosen as an owner, assignee or colleague until they accept
  - A person without a password gets a one-time set-up link (7 days; a new one ends the older one) by email; whoever invited also sees it once, to copy. A person who already signs in gets an email saying which business added them
  - The invitation is accepted the first time the person enters the business after signing in
  - An invitation not accepted yet can be sent again (a new link) or cancelled. Somebody who already is a member, invited or deactivated, cannot be invited again (ALREADY_MEMBER)
- Teams are managed by admins and members who manage members (docs/adr/0023). Team names are unique in the tenant, case ignored. An invitation can name the team
- Changing a member's team moves the team of all records they own. Invoices, reviews and sent messages keep the team they had at that time. Somebody who is not an admin changes the team only of others whose role is within their own, never their own
- Deactivating a member asks who gets their work, an active colleague: every customer of theirs, their open leads, unfinished projects, open tasks and planned meetings move to that member, with that member's team; conversations, invoices and reviews follow their record. A source that gave its enquiries to them gives them to that member. Closed leads, completed projects, quotes, activities, sent messages and files stay with them. The dialog shows how much moves. A deactivated member cannot enter the business and can be brought back with the same role and team; the work that moved stays where it went
- Nobody can deactivate themselves. The only admin cannot change their own role or be deactivated. Somebody who is not an admin deactivates and brings back only members whose role is within their own
- A forgotten password is reset with a link by email (docs/adr/0023): it works once and for 1 hour, and a new one ends the older one. Asking never tells whether the email has an account. The new password signs the person out everywhere
- A member can pause new enquiries for themselves; members who manage members can pause or resume anybody. A paused member gets no automatic pool assignments; nothing else changes (Sprint 16)
- A team with members cannot be deleted. A team whose active members have no role with team scope is marked as having no manager
- Roles are set up per tenant; a new tenant starts with Sales rep, Manager and Admin. A role in use (by any membership, also a deactivated one) cannot be deleted
- Admin is fixed and can do everything: it cannot be renamed, changed or deleted. Only an admin adds, renames, changes or deletes roles. A new role starts as a copy of another one, so only the differences need a change. Role names are unique in the tenant, case ignored
- A role sets three reaches (see "Data access scope") and a set of permissions, one per feature block (below). A change works from the next request of every member with the role
- Members who manage members (and admins) change a member's role. Only an admin gives the Admin role or takes it away; somebody who is not an admin cannot change their own role. Somebody who is not an admin only gives roles within their own, and only changes the role of a member whose role now is within their own: within means not Admin, no permission they lack, and no scope wider than theirs (OWN < TEAM < ALL; for hand-over NONE < TEAM < ALL). So a manager cannot raise anybody above themselves, nor change somebody above them. Giving a role that works with the records of a team to a member without a team is allowed: they see only their own records until they get a team
- Changes to roles and to a member's role go to the audit log (PERMISSION_CHANGE), with ids and the names of the changed fields only

## Platform admin (docs/adr/0017)

- A platform admin is a user with the platform flag, not a role of any business. They open businesses, and suspend and reactivate them, at /platform; they see no customers, leads, projects, invoices or settings of a business they are not a member of
- The first platform admin is made at start from CRM_PLATFORM_ADMIN_EMAIL, _NAME and _PASSWORD, only while there is none who can sign in; an existing user with that email keeps their password (or gets that one if they never chose any), a deactivated one stops the start
- Opening a business gives it the default roles, settings and stages and an Admin. A new admin, or one who never chose a password, gets a one-time set-up link (7 days), shown once to the platform admin, who sends it. Someone who already signs in elsewhere just finds the new business. A new link ends the old one
- A business is opened on trial or active, never suspended. Suspended, nobody can enter it and its jobs and public links stop, except unsubscribe links; nothing is deleted. An active business does not go back to trial
- A platform admin with no business goes straight to /platform after sign-in; one with businesses finds "Platform" in the business chooser and the user menu

## Demo business (docs/adr/0024)

- The landing page at "/" lets a visitor enter "Fernwork Demo Builders", an invented business shared by all visitors, as its Admin, Manager or Sales rep, without a password
- In the demo business nothing is delivered: email, SMS and campaigns are marked sent without leaving the CRM, and mail to its inbox addresses is not accepted. Uploading files, signing a checklist, importing, connecting integrations or the mailbox, changing members, invitations, roles or teams, and purging a person are refused. Everything else works as in any business
- Every night at 3:00 New Zealand time everything in it is deleted and made again with invented records dated around that day; its Admin can also do this at once from the user menu ("Reset demo data"). Visitors stay signed in. Its members' emails (under demo.example.com) cannot be invited into any other business

## Data access scope (inside one tenant)

The member's role sets the scope for leads, projects and customers:

- Own: records they own (owner_id)
- Team: records of their team (team_id), and their own; a member without a team sees only their own
- All: everything in the tenant

Also:

- Customers without an owner (Enquiry only) are visible to every member
- Rows that belong to a record follow the rule under "Activities, tasks and meetings"
- Names of related records may be shown even when the record itself cannot be opened
- Enforce the tenant and the scope with query filters plus explicit checks on writes, see docs/architecture.md

Permissions, on top of the scope, one per feature block (a role has some of them; Admin has all):

| Permission      | Allows                                                                     |
| --------------- | -------------------------------------------------------------------------- |
| USE_POOL        | The pool of enquiries                                                      |
| USE_INBOX       | The shared inbox of received mail                                          |
| USE_CAMPAIGNS   | Segments and campaigns                                                     |
| CORRECT_STAGE   | Correcting a lead stage, also reopening a closed lead                      |
| DELETE_RECORDS  | Deleting leads and customers                                               |
| MANAGE_SETTINGS | Business settings, lifecycles, sources, price list, templates, connections |
| MANAGE_MEMBERS  | Inviting, roles, teams, deactivating members, pausing pool assignments     |
| CREATE_INVOICES | Making and approving invoices from a project                               |
| RECORD_PAYMENTS | Recording payments on invoices                                             |

A permission opens the whole feature block; there is no separate read-only level.

## Tenant settings (admin, or role switch "settings")

- Lead stages, project statuses and customer statuses: added, renamed, reordered, coloured and deleted. The fixed outcomes cannot be deleted. A stage or status can be deleted only when nothing uses it
- Lead sources: manual, website form or third-party platform. A website or platform source has a key for its intake address, shown to members who change the settings and replaced on request (the old address stops working at once). A source collected by somebody else needs a privacy notice. A source in use, also by a pool enquiry, can be hidden, not deleted
- Enquiry types: in use ones can be hidden, not deleted
- Company profile, GST registration, quote and invoice numbering and terms
- Price list (services without GST) and standard quotes made from it

## Privacy requests (Privacy Act 2020)

- A person is one customer. Admins only record and answer a request about them, in settings under Data: see their data (access), correct it, or delete it for good (purge). A request has a deadline of 20 working days (Monday to Friday, public holidays not skipped) and ends as completed or declined (with a reason without personal information). Requests are kept as proof of the answer
- Access: a ZIP with data.json (the customer, its leads with stage history, projects, quotes with lines, activities, tasks, meetings, files list, and the title and time of meetings of other customers that invite one of their emails) and the files themselves. Deleted records are included. The first download completes the request; it can be downloaded again
- Correction: replaces the details of the customer and the person copy on every lead (closed and deleted ones too), and the old emails in the invited people of meetings. Another live customer with the new email: DUPLICATE_EMAIL
- Purge: physically deletes the customer, leads, stage history, projects, quotes, activities, tasks, meetings, files (rows, and content with thumbnails after the commit) and notifications about those records, and removes the person's emails from the invited people of other meetings. Works also for a deleted customer. The request stays without the customer. It cannot be undone
- Access, correction and purge also cover the pool enquiries of the person (Sprint 11): export lists them in data.json, correction replaces name, company, phone and email on all of them (an enquiry keeps an email or a phone, so a correction that clears both leaves those two as they are), purge deletes them for good. They are the enquiries with an email or phone held about the person (customer and leads), and those taken into the person's leads
- Each action goes to the audit log (EXPORT, CORRECTION with the names of the changed fields, PURGE) without personal values

## Importing customers

- Admins and roles that change the business settings import customers from a CSV file (UTF-8, comma separated, at most 2000 rows and 2 MB). The first line names the columns: name (required), company_name, job_title, phone, email, address_line1, address_line2, suburb, city, postcode, remark; other columns are ignored
- The whole file has optionally one lead source (and optional detail), and optionally one owner within the role's "create for" reach; without an owner the customers are Enquiry only. A source collected by somebody else makes each customer need the privacy notice
- Every row follows the rules of adding a customer by hand. A row that fails (missing name, invalid value, an email another customer has, also earlier in the same file) is skipped and reported with its line, column and code, never its values. The import and its counts are saved and go to the audit log (IMPORT). Leads are not imported yet

## Privacy notice (IPP3A)

- Data from a source collected by somebody else starts as Notice needed (PENDING) on the lead and the customer
- New data from such a source makes a known customer PENDING again, even when the person was told before
- Marking the person as notified marks the customer and all its pending leads

## Deleting

- Deleting is always a soft delete. Only the privacy purge physically removes rows
- Role switch "delete" is needed to delete leads and customers
- A won lead cannot be deleted. Deleting another lead also soft-deletes its activities, tasks, meetings, quotes, files and inbox conversations (with their received mail) with the same deleted_at
- A customer with open leads or unfinished projects cannot be deleted, counting those of colleagues too
- Deleting a customer soft-deletes its projects, and its activities, tasks, meetings, quotes, files and inbox conversations that do not belong to a lead, with the same deleted_at. Closed leads stay for the history and reports, with their own copy of the person's details
