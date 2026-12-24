# Backend architecture (apps/api)

Status: foundation, the pool (Sprint 11: the pool module, ADR 0006), privacy requests and CSV import of customers (Sprint 10: compliance.privacyrequest, imports.importjob), business settings, customers, leads (Sprint 4), quotes and winning (Sprint 5), projects (Sprint 6: list, board, details, status changes, projects on their own), activities, tasks and meetings with @ mentions and hand-over of open work (Sprint 7: activities module), the notification centre, task reminders (a JobRunr background job) and the home page figures (Sprint 8), files and photos on records (Sprint 9: activities.attachment, ADR 0005). Sign-in, sessions, tenant selection, the tenant condition, the soft-delete filter, Problem Details, paging (PageResponse) and the audit log exist (tenancy module); lifecycle stages, lead sources, enquiry types, the customer lifecycle choices, the company profile, quote and invoice numbering, the price list and standard quotes can be edited (settings module). Customers can be listed, added, edited, given a status and marked as told about the privacy notice, handed over and deleted (sales module), with the access-scope filter on OwnedEntity; leads can be listed (table and board), added for a chosen or matched customer, edited, moved through their stages, closed and corrected, handed over (also with their customer) and deleted, with their stage history; quotes can be sent on open leads (numbered, with the GST rate of the tenant, setting the lead amount), downloaded as PDF (OpenPDF, ADR 0004) and their answer recorded; a lead can be won, which writes its project (sales.project), the won customer status and links its quotes to the project; active members can be listed for choosing an owner or whom to hand over to. Library choices and their reasons: docs/adr/0001-initial-architecture.md

## Project

- One Maven project in apps/api, root package nz.co.fernwork.crm
- Flyway migrations: src/main/resources/db/migration
- Tests sit in src/test/java. They are unit tests of business logic, plus three integration tests (@IntegrationTest, tagged "integration", on PostgreSQL via Testcontainers): the application starts, the OpenAPI spec is written, every table and column has a comment. ./mvnw test leaves the integration tests and the ArchUnit rules (ArchitectureTests) out, ./mvnw verify (CI) runs them (surefire executions in pom.xml)

## Packages

Top-level packages are business modules; inside a module there is one package per model. A model is an aggregate, not a table: child tables live with their parent (quote lines in quote, stage history in lead).

```
nz.co.fernwork.crm
├── CrmApplication.java
├── shared/            web (errors, paging), persistence (base entity, filters, tenant resolver), security (current user), audit
├── tenancy/           auth, tenant, member, team, role, invitation
├── settings/          tenantsettings, lifecyclestage, leadsource, enquirytype, pricelist, standardquote
├── sales/
│   ├── customer/
│   ├── lead/
│   │   ├── dto/                       records the API takes and returns
│   │   │   ├── CreateLeadRequest.java
│   │   │   └── LeadResponse.java
│   │   ├── Lead.java                  entity with its rules (moveTo, win)
│   │   ├── LeadStageHistory.java      child table
│   │   ├── LeadController.java        HTTP endpoints
│   │   ├── LeadService.java           write paths, transactions
│   │   ├── LeadQueries.java           read paths: lists and details as records
│   │   └── LeadRepository.java        package-private Spring Data interface
│   ├── quote/
│   ├── project/
│   └── spi/           the only package of sales that other modules may use
├── activities/
├── compliance/
└── imports/
```

| Class      | Does                                                               | Must not                                               |
| ---------- | ------------------------------------------------------------------ | ------------------------------------------------------ |
| Controller | Validate the request, call the service or queries, return a record | Hold business logic, use a repository or EntityManager |
| Service    | Start the transaction, load the entity, call its methods, save     | Return entities                                        |
| Queries    | Read-only JPQL selected into records, paginated                    | Change data                                            |
| Entity     | Business rules as methods                                          | Have public setters or access the database             |
| Repository | Load and save the entity                                           | Be public                                              |

- Names say what a class is. Spring `@Service` classes end in Service, named after what they manage (LeadService, MembershipService); every class ending in Service is a `@Service` (ArchitectureTests checks both). Read-only query classes end in Queries; other helpers say what they do (TenantTransactionRunner, SecurityErrorHandler). Fields use the full type name (leadRepository, leadService), not short plurals such as leads
- The only sub-package of a model is dto: the public records the API takes and returns (names end in Request or Response, nested records included). Everything else stays flat in the model package, so repositories and entity methods can stay package-private (ADR 0003). Records used only inside the model, such as a query row, stay in the model package and are not public
- No interface + impl pairs. Interfaces only where there is more than one implementation or a dependency has to point the other way: callbacks in the spi packages, and outside systems such as email and file storage
- Interfaces never end in Service (ArchitectureTests checks it). A callback interface ends in Listener (TenantCreatedListener, CustomerDeletionListener); an outside system is named after what it does (EmailSender, FileStorage)
- A class that implements a Listener is named after what it does followed by the interface name, so the name shows when it runs: DefaultSettingsTenantCreatedListener implements TenantCreatedListener (ArchitectureTests checks it)
- A model with only a few simple reads may keep them in its service; split them into a Queries class as soon as lists get filters
- Cross-module code goes through the spi package of the other module. Two kinds: services the module offers, plain `@Service` classes without an interface (e.g. sales.spi.LeadLookupService, called by activities), and interfaces the module calls and others implement (e.g. sales.spi.CustomerDeletionListener, implemented by activities)
- Tests mirror the packages: business rules (entities, small classes, pure functions) as plain unit tests. Endpoints are not covered by integration test suites (AGENTS.md, Code rules); the ArchUnit rules and the schema-comment test stay

## Business modules

The code is split into business modules, one top-level package each under nz.co.fernwork.crm:

| Module     | Contents                                                                                       | May use                                                                                              |
| ---------- | ---------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------- |
| shared     | Base classes, errors, paging, transactions                                                     | nothing                                                                                              |
| tenancy    | Sign-in, tenants, members, teams, roles, invitations                                           | shared                                                                                               |
| settings   | Tenant settings, lifecycle stages, lead sources, enquiry types, price list and standard quotes | shared, tenancy                                                                                      |
| sales      | Customers, leads, quotes, projects                                                             | shared, tenancy, settings, pool                                                                      |
| pool       | Pool enquiries from website forms, platforms and lead ads (phase 2, ADR 0006, ADR 0013)        | shared, tenancy, settings                                                                            |
| activities | Activities, tasks, meetings, files, notifications                                              | shared, tenancy, sales                                                                               |
| messaging  | Templates, sending email and SMS, delivery news (phase 2, ADR 0007; mailbox sending ADR 0011)  | shared, tenancy, settings, sales, activities, calendar                                               |
| inbox      | Received mail, conversations, mailbox sync, platform mail to the pool (ADR 0007, ADR 0011)     | shared, tenancy, settings, sales, activities, pool, messaging, calendar                              |
| campaigns  | Segments, marketing campaigns, unsubscribe page (phase 2, ADR 0008)                            | shared, tenancy, settings, sales, messaging                                                          |
| calendar   | Outlook connections, meeting sync to Outlook and Teams links (phase 2, ADR 0009)               | shared, tenancy, settings, sales, activities                                                         |
| invoicing  | Invoices from projects in Xero or the CRM, sync, overdue notices (phase 2, ADR 0009, ADR 0014) | shared, tenancy, settings, sales, activities, messaging                                              |
| delivery   | Project checklists with sign-off, customer reviews (phase 2, ADR 0010)                         | shared, tenancy, settings, sales, activities, messaging                                              |
| compliance | Privacy requests, audit log                                                                    | shared, tenancy, sales, activities, pool, messaging, inbox, campaigns, calendar, invoicing, delivery |
| imports    | CSV imports                                                                                    | shared, tenancy, settings, sales                                                                     |

- Customers, leads, quotes and projects are one module, because winning a lead writes the lead, the project and the customer in one transaction
- Phase 2 adds its own modules (pool, inbox, messaging, campaigns, invoicing, calendar); their rows go in this table when they are designed
- Data is changed only by its own module. When sales needs a change in activities, for example when a customer is deleted, sales defines an interface in sales.spi and activities implements it, in the same transaction
- Read-only queries may read tables of other modules, for example the name of the owner
- ArchitectureTests (ArchUnit) checks that controllers use no repositories or EntityManager, that no controller method returns an entity (also inside generics such as List or ResponseEntity), that repositories are not public, that entities, mapped superclasses and embeddables have no public setters, that `@Service` classes end in Service, every class ending in Service is a `@Service` no interface ends in Service, a class implementing one of our Listener interfaces ends with its name, Request and Response records sit in a dto package and dto packages hold only records, that only the tenancy module binds the tenant or uses TenantTransactionRunner, and that nothing imports com.fasterxml.jackson except its annotation package (Spring Boot 4 uses Jackson 3, tools.jackson)
- The rules for the "May use" column and for using other modules only through their spi package are added with the first business module

## Rules

- Controllers stay thin: no business logic, no repositories or EntityManager. Simple validation on the request records, rules in the entities, data access in repositories and query classes
- Read-only queries are JPQL selected straight into records (select new ...), so the tenant, scope and soft-delete conditions apply; never return entities from the API. JdbcClient is only for complex reports
- Write paths load the entity, call a domain method (e.g. lead.moveTo(stage)), then save
- Transactions start in the service that handles the request, never in controllers
- Hibernate `@TenantId` on the base entity fills tenant_id on insert and refuses changes to rows of another tenant. A common entity listener fills created_by_id and the timestamps and rejects hard deletes
- Set spring.jpa.open-in-view to false, so no query runs while the response is written
- API shapes, pagination and errors: docs/api-conventions.md
- Schema changes: docs/db-migration.md

## Session and tenant

- The cookie `crm_session` holds only the session id. The user id and the current tenant id are stored in the session on the server
- Every request checks the user, membership and tenant against the database, so deactivating one of them, or changing a role, takes effect at once
- A session lasts 8 hours. Changing the password ends the other sessions of the user
- Only the sign-in and switch-tenant endpoints set the current tenant, after checking for an active membership. They also change the session id
- A current-user interface gives the user, tenant, role (with its scope and switches, loaded from the roles table) and team to the rest of the code. Nothing else may decide the current tenant
- Endpoints that work with tenant data refuse requests without a current tenant (TENANT_REQUIRED)
- With several active memberships the user picks a tenant after signing in; with one, it is entered automatically
- Count sign-in attempts in one SQL statement before checking the password; 5 failures lock the user for 15 minutes
- CSRF protection stays on for every request that changes data (`csrf.spa()`: token in a cookie that the frontend sends back in a header)

## Query filters

Three conditions apply to every query on business data: tenant, soft delete and access scope (docs/domain-model.md). Without a current tenant, queries return no rows.

- Tenant: Hibernate `@TenantId` with a tenant resolver that reads the current tenant from the session. It applies to every JPA query and to loading by id, and cannot be switched off. The root tenant (all tenants) is allowed only in the sign-in exception below
- Soft delete and access scope: Hibernate filters, enabled automatically in every session (`autoEnabled`, with `applyToLoadByKey`). The soft-delete filter is declared on BaseEntity

- The scope comes from the role of the current membership: own (owner_id), team (team_id, plus their own records; without a team only their own) or all. The filter is declared on OwnedEntity and reads its parameters from the member bound to the request (AccessScopeParameters)
- Work without a member, such as tenant provisioning or a background job in TenantTransactionRunner, sees every record of its tenant; the tenant condition still applies
- Customers without an owner (Enquiry only) pass the scope filter for every member
- Quotes, activities, tasks, meetings and files pass when the user owns them, or may open their lead or project, or their customer when they have neither. Child tables follow their parent
- Quotes therefore have no access-scope filter of their own (Quote extends BaseEntity, with owner_id and team_id recording who made it): QuoteService reads the lead through the scope-filtered lead model (sales.lead.QuoteLeadService) before it shows or changes a quote
- Filters must also apply when an entity is loaded by id (applyToLoadByKey)
- Native SQL and JdbcClient are not filtered: they must contain the tenant, soft-delete and scope conditions themselves, and need a cross-tenant test
- Segment audiences (campaigns, ADR 0008) are plain SQL, because a background job asks them for a campaign owner who is not signed in: SegmentAudienceQueries writes the tenant, soft-delete and scope conditions of the viewer itself
- Campaign dispatch may discover tenant IDs across businesses with due campaigns or recipient work. The tenant job rechecks the owner's active membership and scope. Queued recipient jobs check current consent, address and access while holding the customer row lock through submission. The tenant row serializes daily-limit reservations. This counter holds timestamps and survives a person's purge.
- The campaign unsubscribe page and authenticated broadcast webhook resolve the tenant from a random recipient token or the Postmark metadata ID. CampaignRecipientLookup returns only IDs. The two reviewed handlers then run with TenantWorkService and record consent changes through sales. CampaignPersonDataService uses the admin-only privacy exception to export or purge tenant-scoped recipient history and excludes the unsubscribe token from exports.
- The tenant condition is never bypassed. The scope or soft-delete filter may be switched off only in the reviewed exceptions below, with the reason in a comment

Reviewed exceptions:

- Sign-in reads the memberships of the user who is signing in, before a tenant is known (root tenant, only in this query)
- The public pool intake (docs/adr/0006-pool-intake.md) has no session. One plain-SQL query across tenants finds the tenant and the source behind an intake key and returns nothing else (settings.spi.LeadSourceIntakeService); the enquiry is then written inside that tenant (tenancy.spi.TenantWorkService, which only the pool module may use: ArchitectureTests checks it)
- Lead ads (docs/adr/0013-lead-ad-intake.md): a Google Ads lead form is looked up by its key like the intake. The Meta webhook knows only a Page id: one plain-SQL query across tenants returns the tenant and Page row ids that take its leads and nothing else (pool.meta.MetaPageLookup); a job per tenant then fetches and writes the lead inside that tenant. Whether a lead was already stored is checked with plain SQL that also sees deleted pool enquiries, with the tenant condition written out (PoolEnquiryRepository.existsExternal)
- Pool enquiries have no owner and no access-scope filter: every member with the role switch "use the pool" sees all open enquiries of the tenant (pool.PoolService checks the switch)
- Deleting a customer ignores the scope for its leads, projects and linked records, because they can belong to colleagues: open ones block the delete, the rest is deleted with it (open leads: sales.lead.CustomerLeadsService; projects: sales.customer.CustomerWork, to move to sales.project later; other modules join through sales.spi.CustomerDeletionListener)
- Winning or deleting a lead ignores the scope for its activities, tasks, meetings, quotes and files, because they can belong to colleagues and must follow the lead (activities and tasks: native updates in ActivityRepository and TaskRepository, run by listeners that implement sales.spi.LeadDeletionListener, CustomerDeletionListener and LeadWonListener)
- Privacy requests (compliance module) export, correct and purge the data of one person: plain SQL that ignores the soft-delete condition and the access scope, because a deleted record is still personal information. Admins only, checked again in each class (sales.spi.CustomerPersonDataService, activities.spi.ActivityPersonDataService, activities.attachment.AttachmentPersonDataService); the tenant condition is always there and the customer row is locked first. The purge deletes the activities rows before the sales rows (foreign keys) and the file content only after the commit
- Handing a customer, lead or project over also gives the open tasks and planned meetings of the old owner on that record (for a customer: the rows on no lead or project, and those of the leads that move along; for a project: also the rows from its lead) to the new owner, whoever owns the rows. The invoices and the review of a project move too (invoicing.invoice.MoveInvoicesHandOverListener, delivery.review.MoveReviewsHandOverListener); native updates in TaskRepository and MeetingRepository, run by listeners that implement sales.spi.HandOverListener. The note is saved as an activity and the new owner gets a RECORD_ASSIGNED notification (activities.activity.NoteHandOverListener)
- A colleague may be told about a note (MENTION notification), or be assigned a task, only when they may open the record under their own access scope: MemberLookupService.MemberAccess.mayOpen compares the owner and team of the lead, project or customer (WorkRecordService.WorkRecord.openableBy) with the colleague's scope
- Activities, tasks and meetings have no access-scope filter (ActivityService, TaskService, MeetingService): they follow their lead or project, or their customer when they have neither, checked through sales.spi.WorkRecordService before a list is read or a row is added. Whoever is assigned a task (owner_id) always sees it on My tasks; the lead or project names on it come through the scope filter, so they are missing when the member cannot open the record. Adding a row locks the customer, then the lead or project (WorkRecordService.lock), and the assignee's membership for share
- Handing over a customer ignores the scope for its open leads and projects of the old owner, which the new owner may take along (leads: sales.lead.CustomerLeadsService.lockOpenLeadsOf and handOver). Marking a customer as told about the privacy notice marks its pending leads too, whoever owns them (CustomerLeadsService.markPrivacyNotified)
- Deactivating a member ignores the scope for the records they own, which move to the new owner
- Checking whether a lifecycle stage, source, enquiry type, service, role or team is in use ignores the scope, and the soft-delete filter for references that must stay valid
- Answering a create or hand-over of a customer, lead or project reads that row without the scope filter, because a role may give records to colleagues whose records it cannot open (create or hand-over reach wider than scope); the filter is enabled again right after (sales.customer.CustomerQueries.findAfterOwnerChange, sales.lead.LeadQueries.findAfterOwnerChange, sales.project.ProjectQueries.findAfterOwnerChange)
- Checking whether another customer already uses an email ignores the scope, because the email is unique in the tenant (sales.customer.CustomerEmails)
- A new lead for a known person is matched to that customer by email or phone, whoever owns it, and changes it (first owner, empty company name, pending privacy notice); its name is shown on the lead also to members who cannot open it (sales.customer.CustomerMatches, CustomerRepository.findAndLockIgnoringScope)
- Changing the stage of a lead locks its customer first, also when a colleague owns the customer (CustomerService.lockForLeadChange)
- Winning a lead moves its customer to the won customer status, whoever owns the customer (CustomerService.markLeadWon), and links the lead's quotes to the project whoever made them (sales.spi.LeadWonListener, implemented by sales.quote.LinkQuotesLeadWonListener; activities and tasks link too (activities.activity, activities.task); meetings link too (activities.meeting); so do files, activities.attachment)
- A lead's Returned or Resurrected label is counted from the earlier closed leads of its customer and their projects, whoever owns them; plain SQL that reads counts only (sales.lead.LeadComebacks)
- A project on its own belongs to the owner of its customer, who can be a colleague whose records the member cannot open; the answer to the create reads the new row without the scope filter, which is enabled again right after (sales.project.ProjectQueries.findAfterOwnerChange). The names of the customers on project lists come from plain SQL on the customers of the tenant, whoever owns them (sales.customer.CustomerMatches.names); searching projects by customer name looks up the matching customers the same way (CustomerMatches.idsByName, capped at 500)
- Marking a lead's person as told about the privacy notice marks their customer and its other pending leads too, whoever owns them (CustomerService.markPersonNotified)

## Records of one customer

Rules that involve several records of a customer (no open leads or projects when deleting, winning a lead) need the customer row locked first, inside a transaction; read the records after that. Always lock before changing other tables, so that requests cannot deadlock. Winning, closing or deleting a lead also locks the lead, always after the customer. Adding a lead or project to a customer, or an activity, task, meeting, quote or file to a lead, must take the same lock. Taking a quote number locks the tenant_settings row last. Sending a quote locks: the customer, the lead, the lead stages (share), the services of its lines (share), then tenant_settings (sales.quote.QuoteService). Creating a project on its own locks: the customer, the owner's membership (share; the new customer status too for an Enquiry only customer), then the project statuses and the enquiry type (share) (sales.project.ProjectService.create). Changing the status of a project locks: the customer, the project, then the project statuses (share). Handing a project over locks: the customer, the project, then the new owner's membership (share) (sales.project.ProjectService.handOver). Winning a lead locks: the customer, the lead, the lead owner's membership (share), then the lead stages, project statuses, the enquiry type and the won customer status (share) (sales.lead.LeadService.win). Creating a lead from a pool enquiry locks the pool enquiry last, after the lead is written (pool.PoolService.takeForLead); discarding an enquiry locks only that enquiry. The intake locks the source and the enquiry type (share) before it writes the enquiry.

## Settings rows in use

A lifecycle stage, lead source, enquiry type or service in use cannot be deleted. The check and the delete must not miss a link written at the same time:

- Deleting locks the row first (for update); saving the stages of a kind locks all stages of that kind. Only then are the links counted
- Writing a lead, project or customer that links to a stage, source or enquiry type locks that row for share first, and fails when the row is gone
- Writing a line of a standard quote or a quote locks its service for share first. Saving a standard quote locks the standard quote, then its services
- Choosing the new and won customer statuses locks those stages for share, then the tenant_settings row
- Saving the company profile locks the tenants row (business name), then the tenant_settings row
- Giving a record to an owner locks the owner's tenant_memberships row for share (tenancy.spi.MemberLookupService), so deactivating them or changing their team, which lock it for update and move the records they own, cannot miss the new record
- Lock order: customer, lead, then the owner's membership, then stages, sources and enquiry types (all share locks of one level, in any order), then standard quotes, then services, then the tenants row, then tenant_settings, always last

## Background jobs

- JobRunr (ADR 0001) runs them, with its tables in the schema `jobs` (Flyway V4 creates the schema; JobRunr creates its own tables there when the application starts). The background job server is on in the dev and prod profiles and off in tests, which call the job classes directly; the dashboard stays off until it is protected
- A job always carries the tenant it works for (AGENTS.md). A recurring job only finds which tenants have work and queues one job per tenant with the tenant id as its argument; that job runs its work in `TenantTransactionRunner.inTenant`, so the tenant, soft-delete and the rest of the filters apply as in a request. ArchitectureTests lets only classes with a JobRunr `@Job` method use `TenantTransactionRunner` besides the tenancy module
- Jobs must be safe to repeat and to run twice at once: the work is marked done in the same transaction (task reminders: `reminded_at`) and rows are read with `for update skip locked`
- Reviewed exception: the recurring job that finds the tenants reads one column (tenant_id) across all tenants with plain SQL (activities.task.TaskReminderJob.tenantsWithDueReminders)
- Task reminders: every minute, for each tenant with an open task whose `remind_at` has passed and `reminded_at` is empty, the assignee gets a TASK_DUE notification and the task is marked as reminded; changing the reminder time makes it due again. At most 200 per tenant and minute

## Email and SMS (Sprint 12, ADR 0007)

- Providers are chosen by configuration (environment variables, never the database): `crm.messaging.postmark.server-token`, `crm.messaging.from-address` (the verified sending address), `crm.messaging.postmark.webhook-secret`, `crm.messaging.twilio.account-sid`, `crm.messaging.twilio.auth-token`, `crm.public-base-url` (the public https address of the API, for Twilio's status callback and its signature), `crm.messaging.inbound-domain` (the domain whose MX points at Postmark inbound; without it a reply goes to the sender's own email and no mail is taken), `crm.messaging.postmark.inbound-secret`, `crm.messaging.sms-daily-limit` (default 100 per 24 hours), `crm.messaging.email-daily-limit` (default 500). Without the token the senders deliver nothing and log only that. Known limit: a delivery callback that arrives before the job has stored the provider's id is lost (the message stays SENT), and a crash between the provider call and writing SENT leaves the message QUEUED; a sweeper job for old QUEUED messages is a later improvement
- `shared.mail.EmailSender` and `messaging.provider.SmsSender` are the only code that talks to a provider; no SDK, plain HTTP through RestClient
- Sending locks like adding an activity (WorkRecordService.lock: customer, then lead or project), saves the activity and the QUEUED message, and queues `SendMessageJob` after the commit. The job runs in the tenant, calls the provider outside any transaction and writes SENT or FAILED; provider trouble is tried three times (after one and two minutes)
- Reviewed exception: delivery news (`messaging.message.MessageDeliveryNewsService`) has no session; one plain-SQL update across tenants finds the message by the provider's id and moves its status forward, after the request proved itself (Postmark: password of the Basic authentication in the webhook address; Twilio: request signature). Without the configured secret every such request is refused
- Inbound mail (`inbox` module, ADR 0007): the webhook `POST /api/v1/public/inbound/email` has no session and proves itself with the password of the Basic authentication in its address (`crm.messaging.postmark.inbound-secret`; refused when unset). The recipient address decides the tenant and what happens: reviewed exception, `inbox.message.InboundAddressLookup` runs one plain-SQL lookup across tenants per key (reply token of a sent message, inbox key of tenant_settings, mail key of a platform source) and returns ids only; the work then runs in that tenant (tenancy.spi.TenantWorkService, which the pool and inbox modules may use: ArchitectureTests checks it). A reply is filed with the customer row locked (plain SQL `for update`, there is no member) on the record of the message it answers, as an activity of whoever sent that message, who gets a REPLY_RECEIVED notification. The inbox has no access-scope filter: every member with the switch "use the inbox" sees all messages
- Reviewed exception: `messaging.spi.MessagingPersonDataService` exports and purges the messages of one customer with plain SQL that ignores soft delete and scope (admins only), like the other person data services; the purge runs before the activities purge

## Conversations, mailboxes and pool assignment (Sprint 16 and 17, ADR 0011)

- Conversations belong to the messaging module (`messaging.conversation`), because inbox may use messaging but not the other way round, and a sent email starts or joins its conversation in the same transaction. Inbox reads and changes them only through `messaging.spi.InboxConversationService` (find, find for received mail, received, link, delete, the sent emails of a thread); the inbox lists and threads are JPQL in `inbox.message.InboxThreadQueries`, so the tenant and soft-delete filters apply by themselves (conversations have no scope filter; the service applies the mailbox rules below). A reply written in a conversation goes through `messaging` like any send, with the conversation id; messaging checks that the conversation is linked to the same record and address
- Threading: every sent email gets its own Message-ID (`<uuid@domain of crm.messaging.from-address>`) and the send job adds In-Reply-To and References from the earlier mail of its conversation. Received mail joins, in this order: the conversation of the sent message its reply address names (same outside address); a conversation of the same mailbox and outside address that holds a message named by In-Reply-To or References; otherwise a new conversation. Never by subject or sender alone
- Conversations have no access-scope filter. Before a list is read or a row is changed the service applies the mailbox rules: SHARED and unlinked needs the switch "use the inbox"; PERSONAL and unlinked needs the member to be mailbox_user_id (Sprint 17); linked follows the record through `sales.spi.WorkRecordService`. Assigned to me lists the member's own linked conversations (owner_id). In the shared list a member may see that a linked conversation exists without its text when they cannot open its record
- Lock order: customer, lead or project, conversation, then its messages
- Claiming and automatic assignment live in sales, which already takes pool enquiries (`LeadService.claimFromPool` and `assignFromPool`, endpoint `POST /api/v1/leads/from-pool/{enquiryId}`). They read the enquiry without a lock (`pool.spi.PoolTakeService.forLead`), write the lead like the new-lead form, then lock and take the enquiry; a colleague who was first makes the take fail with CONFLICT and nothing is saved. After the take, in the same transaction, sales calls `sales.spi.LeadFromPoolListener` (also for a lead made through the form): inbox links the enquiry's conversation to the lead and files its mail; activities notifies the owner of an automatic assignment (RECORD_ASSIGNED). The listener gets the customer, owner and team from sales, because the member may have made the lead for a colleague they cannot open. Lock order: customer, lead, enquiry, conversation, its messages. A conversation that an open enquiry came from cannot be linked or deleted in the inbox (CONFLICT); should it still be gone or linked, the listener leaves it and keeps the lead
- "Create lead" on a conversation sends `conversationId` with the new lead; sales calls `sales.spi.LeadFromConversationListener` in the same transaction, and inbox links the conversation (the member must be able to read it). Not a second request, because the lead may be made for a colleague the member cannot open
- Received mail reads the conversation's link before it locks the customer, then checks it again once the conversation is locked (`ConversationService.received` reads the locked row again); a link made in between rolls the store back and it runs again, so the mail is filed
- Automatic assignment: the pool registers an after-commit hook when it stores an enquiry of an AUTO source, which calls `pool.spi.PoolEnquiryArrivedListener` (implemented in `sales.lead.AutoAssignPoolEnquiryArrivedListener`). That runs, still inside the intake request and without a session, `tenancy.spi.ActingMemberService` as the source's member (a reviewed entry point; ArchitectureTests lists who may use it) in a new transaction, which writes nothing when the member is inactive or has paused (accepting_work false). Any failure leaves the enquiry open in the pool and is logged with ids only; the intake still answers as accepted. The pool checks that an automatic take runs as the member the source assigns to
- Handing over and winning move conversations through the existing `sales.spi.HandOverListener` and `sales.spi.LeadWonListener` (implemented in messaging), with native updates like tasks
- Sprint 17: the Microsoft connection stays in calendar (`calendar.connection`); `calendar.spi.MicrosoftAccessService` gives a fresh access token for a member and reports a lost connection. Inbox runs `MailboxSyncJob` (every minute, one job per tenant with mail turned on; reviewed exception like the calendar job: it reads tenant ids with mail-enabled connections across tenants) and stores mail through the same intake code as the shared inbox. Messaging sends through `MailboxEmailSender` (Graph sendMail) when the member has mail on, else Postmark
- Reviewed exception: the purge and the export of a person include conversations and personal mail with plain SQL (`inbox.spi.InboxPersonDataService`, admins only), as for the other person data services. Deleting a member's unlinked personal conversations on disconnect or deactivation runs in inbox through `calendar.spi.MailboxClosedListener`

## Outlook calendar (Sprint 14, ADR 0009)

- `calendar.provider.CalendarClient` is the only code that talks to Microsoft (plain HTTPS through RestClient); without `crm.integrations.microsoft.client-id` and `client-secret` a Local client is used. Other settings: `crm.integrations.token-key` (base64, 32 bytes; tokens are stored with `shared.crypto.TokenCipher`), `crm.public-base-url` (the OAuth callback address). With a Microsoft client id but no token key nobody can connect (INTEGRATION_NOT_CONFIGURED)
- Meetings are written to Outlook by a state machine on the meeting row (calendar_sync_state): the meeting module marks PENDING when a meeting is planned, changed, deleted (if it has an event) or handed over; `calendar.sync.CalendarSyncJob` (every minute, one job per tenant) claims up to 50 pending meetings with `for update skip locked`, calls Microsoft outside any transaction and stores the result. Reviewed exception: `activities.spi.MeetingCalendarService` is plain SQL on meetings across soft delete (deleted meetings must leave Outlook), with the tenant condition written out, and finds tenants with waiting meetings across tenants (tenant ids only). Its writes do not change `version`
- A member's connection is read and used only for that member: the connection service takes the id of the signed-in member, except the sync job, which asks for the owner of a meeting inside the tenant (CalendarConnectionService.accessFor). The refresh token is used under a row lock and a refresh Microsoft refuses marks the connection NEEDS_RECONNECT
- The privacy purge returns the Outlook events of the deleted meetings; `calendar.spi.CalendarCleanupService` queues one job per event after the commit (ids only)

## Xero invoices (Sprint 14, ADR 0009)

- `invoicing.provider.XeroClient` is the only code that talks to Xero (plain HTTPS through RestClient); without `crm.integrations.xero.client-id` and `client-secret` a Local client is used on a development machine (dev or test profile) and connecting is refused elsewhere. Other settings: `crm.integrations.token-key`, `crm.public-base-url`, `crm.integrations.xero.scopes` (default `offline_access accounting.invoices accounting.contacts accounting.settings.read accounting.payments`)
- The Xero connection belongs to the business (one live row). Xero replaces the refresh token on every use, so `XeroConnectionService.accessFor` reads the row with `for update`, saves the new refresh token with the new access token in the same transaction, and returns a token to the job; the HTTP call to Xero for the refresh is made inside that transaction. Connecting and disconnecting need the role switch for business settings
- Invoices follow their project for access (`sales.spi.WorkRecordService`, the customer then the project locked, like adding an activity); `sales.spi.ProjectQuoteService` reads the project's quotes and lines with plain SQL (tenant condition written out, after the project is opened through the access scope). Making one or trying again needs the role switch "create invoices"
- `InvoiceFormService` reads the lists of the invoice form (kept in memory for ten minutes per business) and whole invoices from Xero during a request, outside any transaction; `InvoiceService.create` reads the lists before its transaction starts and checks the lines against them (`InvoiceContent`)
- `CreateInvoiceJob` makes one invoice in Xero outside any transaction with the invoice id as the idempotency key; trouble that may pass is tried three times. `InvoiceSyncJob` runs every hour: reviewed exception, it reads tenant ids with open invoices across tenants (plain SQL, ids only); one job per business then copies status, number, due date and amounts and sends one INVOICE_OVERDUE or INVOICE_PAID notification through `activities.spi.InvoiceNotificationService`
- `InvoiceActionService` changes statuses and records payments during the request: check the access in a short transaction, ask Xero how the invoice stands (INVOICE_CHANGED when that is not what the member saw), change it in Xero, read it back, then save it with the row locked and an audit entry (INVOICE_STATUS, INVOICE_PAYMENT). `XeroRequests` makes the calls and renews a refused token once. `InvoiceSyncJob` skips a row saved after it asked Xero
- `InvoiceQueries` lists invoices across projects through a left join on Project, whose filters bring the access scope and soft delete; an invoice without a visible project is left out. Reviewed exception: admins also see invoices made in the CRM whose project was deleted or whose customer was purged (`InvoiceAccess` opens them), because the CRM has the only original
- `OwnInvoiceService` (ADR 0014) handles invoices made in the CRM, in one transaction with no job: content, approval, changes, payments and the PDF. `Invoice.getSource` decides, not the current Xero connection. The number is taken from tenant_settings with `for update`, always the last lock. `InvoicePdfWriter` and `QuotePdfWriter` share `shared.pdf.PdfDocumentWriter`; messaging attaches the PDF through `messaging.spi.InvoiceAttachmentSource`
- Reviewed exception: `invoicing.spi.InvoicePersonDataService` exports and purges the invoices and Xero contact links of one customer with plain SQL that ignores soft delete and scope (admins only); it runs before the sales purge. Issued invoices made in the CRM are kept and lose their links to customer, project and quote. The copies in Xero are not touched

## Delivery: online quote answer, reviews, checklists (Sprint 15, ADR 0010)

- The quote and review pages are public (`/api/v1/public/quotes/{token}`, `/api/v1/public/reviews/{token}`). Reviewed exception: one plain-SQL lookup per token across tenants returns the tenant id and the row id only (`QuoteAnswerLookup`, `ReviewLookup`); the rest runs with `TenantWorkService` like the pool intake. The tenant condition is never bypassed after that. Rate limiting per token and per IP uses the pool's limiter (moved to `shared`)
- Accepting a quote online writes the quote, the lead and the project in one transaction inside `sales` (`LeadService` win); the notification goes out through `sales.spi.QuoteAnsweredListener` implemented in activities
- `delivery` reacts to a project becoming Completed through `sales.spi.ProjectCompletedListener`; the review email is a JobRunr job with the tenant id and the project's owner, written as that owner (`tenancy.spi.ActingMemberService`, which binds the member for the work of a public page or job; only the reviewed entry points use it) through `messaging.spi.MemberEmailService`. The signature PNG is stored through `activities.spi.ProjectFileService` (also the hide and the NOTE activity); the PNG magic bytes and the size are checked in `delivery.checklist.SignaturePng`. Checklist writes lock the customer, the project, then the checklist (`ChecklistService`)
- Reviewed exception: `delivery.spi.DeliveryPersonDataService` exports (section `delivery` of the privacy export) and purges the reviews and checklists of one customer with plain SQL that ignores soft delete and scope (admins only); it runs before the sales purge

## Lead ads: Google Ads lead forms and Meta (ADR 0013)

- Both live in the pool module (`pool.google`, `pool.meta`, `pool.meta.provider`). Either way the lead becomes a `pool.PlatformLead` (trimmed, cut to length, named after its email or phone when it has no name) and is written by `PoolIntakeService.storePlatformLead` inside the tenant, which skips a lead the source already has (pool_enquiries.external_id; plain SQL that also sees deleted rows, with the tenant condition written out)
- Google: `POST /api/v1/public/google-leads` has no session; the key in the body is the intake key of a source, looked up as for the website form (`settings.spi.LeadSourceIntakeService`) with the same rate limits, then the lead is written with `TenantWorkService`. Answers 200 with `{}`
- Meta: connecting (Facebook Login in a small window; Facebook returns to the app page `/settings/meta/callback`, outside the session guards, which posts the code to `POST /api/v1/integrations/meta/complete` with the session and CSRF token and reports a missing session as a failure; a GET callback on the API answered 401 on the return from facebook.com in testing) stores every Page the admin manages with its page access token, encrypted with `TokenCipher`; choosing a platform source for a Page (one for Facebook leads, one for Instagram leads) subscribes the app to its leadgen events. Meta is never called while a transaction is open. The webhook `GET/POST /api/v1/public/meta/webhook` has no session: the GET answers Meta's address check with the verify token, every POST must carry a valid `X-Hub-Signature-256` of the app secret (refused when unset). Reviewed exception: `pool.meta.MetaPageLookup` finds the tenants and Page rows of a Page id across tenants with plain SQL (ids only). For each, `pool.meta.FetchMetaLeadJob` (JobRunr, carries the tenant id) fetches the lead from the Graph API outside any transaction and writes it in the tenant; a refused token marks the Page NEEDS_RECONNECT
- Configuration from the environment: `CRM_INTEGRATIONS_META_APP_ID`, `CRM_INTEGRATIONS_META_APP_SECRET`, `CRM_INTEGRATIONS_META_VERIFY_TOKEN` (optional `..._GRAPH_VERSION`, `..._SCOPES`). Without an app a development machine uses `LocalMetaClient` (two invented Pages, invented leads) and the fixed local app secret and verify token of `MetaWebhookSecrets`; any other server refuses to connect and refuses every webhook delivery

## Logging

Request logs leave out the query string because search terms can be personal information. The production proxies (Caddy, nginx) must do the same. Do not log SQL parameters.

## Before the first production deployment

- Configure forwarded headers for the proxies, so the audit log stores the real IP address
- Add a rate limit per IP address to the login endpoint (it needs the real address)
- The delivery webhooks of the email and SMS providers (ADR 0007) are reachable from the internet over HTTPS at `/api/v1/public/messages/`; the proxies must not write the path of `/api/v1/public/` requests to their access logs
- The pool intake (ADR 0006) needs the same real address for its limit per source and address. The proxies must overwrite the forwarded address with the one they see (`$remote_addr`, not `$proxy_add_x_forwarded_for`, which keeps what a client sent), and must not write the path of `/api/v1/public/` requests to their access logs, because the intake key is in it
- Lead ads (ADR 0013): `/api/v1/public/google-leads` and `/api/v1/public/meta/webhook` must be reachable over HTTPS. The Meta app needs App Review (Advanced Access for the Page and lead permissions) and Business Verification before businesses other than the app's own testers can connect
