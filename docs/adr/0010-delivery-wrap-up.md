# 0010 Online quote answer, customer reviews, and project checklist with sign-off

- Date: 2026-12-22
- Status: Accepted

## Context

- Phase 2, Sprint 15 closes the job from the customer's side: the customer answers a quote online, the business checks the work against a list and the customer signs it off, and the customer is asked how it went
- ADR 0004 already says the server must make the quote PDF without a browser because customers open quotes online in this sprint. ADR 0006 and ADR 0008 already have public pages that find their tenant from a random token
- Customers have no account in the CRM and will not get one. Everything a customer does happens on a page opened from a link, or on a member's device in front of them (the signature)

## Decision

### Shared rules for the two public pages (quote, review)

- Each page is opened with a random token (32 bytes from SecureRandom, base64url, 43 characters) that belongs to one quote or one review. The token is the only secret; it never expires by itself (a quote page stops accepting answers after the quote's valid-until day, a review after it is answered)
- The tokens are looked up across tenants with one plain-SQL query that returns the tenant id and the row id and nothing else, a reviewed exception to the tenant filter exactly like the intake key of ADR 0006 and the unsubscribe token of ADR 0008. After that the work runs inside that tenant through `TenantWorkService`
- The endpoints are under `/api/v1/public/quotes/{token}` and `/api/v1/public/reviews/{token}`; the pages are `/q/{token}` and `/r/{token}` of the web app, outside the app shell and the sign-in. A wrong, deleted or hidden token is answered as not found, whatever the reason
- Rate limited per token and per IP address with the limiter of the pool (moved to `shared` when this sprint needs it). The proxy must keep the token paths out of its access logs (same go-live note as ADR 0006 and ADR 0008)
- A public request never returns more than the page shows. It returns no id of a lead, project or member, and no personal information of anybody but the customer's own name on the quote

### Online quote answer (module sales, package quote)

- A quote gets a token when it is made (existing quotes get one in the migration). The send form of a quote email puts the link in its default text, and a "Copy customer link" button on the quote serves SMS and chat. The address comes from `crm.public-base-url` in the email of a review request; the quote link is built by the browser from its own address
- The page shows what the PDF shows (the business, the customer's name, lines, GST, note, terms, valid until) and a PDF download made by the same `QuotePdfWriter`. While the quote is Sent and not past its valid-until day (today in the tenant's time zone) it has two buttons:
  - Accept: the customer types their name and ticks a box that says they accept this quote. The quote becomes Accepted with the name and the time
  - Decline: an optional reason (1000 characters at most). The quote becomes Declined
- An answer is final for the customer (a second answer is refused with CONFLICT and the page shows the recorded one). A member can still put the status back by hand; doing so clears the online answer so the link works again
- Accepting wins the lead without anybody in the office: when the quote is on a lead, the lead is open, and it is the lead's newest quote, `LeadService.winForAcceptedQuote` wins it, running as the lead's owner through `tenancy.spi.ActingMemberService` (so the rules and listeners written for members apply unchanged; when the owner is no longer an active member only the answer is recorded) with the quote's total excluding GST as the amount and creates the project, exactly like the win button. The lead's owner owns the project and the stage history says "Quote accepted online" with no member as the actor. If the lead is closed, the quote is not the newest, or it belongs to a project, only the answer is recorded
- The owner of the quote's lead or project gets a notification (QUOTE_ACCEPTED, or QUOTE_DECLINED) through `sales.spi.QuoteAnsweredListener`, implemented in activities. The notification says the quote was accepted; the lead's page shows whether it was won
- Why not only record the answer: the prototype agreed that nobody in the office should have to act; the risk is a customer's mistake, and that is why the name and the tick are required and the status can be put back by hand. The lead's win can still be corrected with the existing stage correction

### Customer review (module delivery, package review)

- A project has at most one review: a row with its own token, created when the customer is asked
- Asking: a member who may open the project presses "Ask for a review" (needs the customer's email), or the business has turned on "Ask for a review when a project is completed" in the settings and the project reaches Completed. Both send one email through the normal send path of a project (`messaging.spi.MemberEmailService`), as the member who pressed the button, or as the project's owner when it is automatic (`tenancy.spi.ActingMemberService`). It is saved as an EMAIL activity on the project and replies reach the inbox. An automatic request is made after the commit, by `sales.spi.ProjectCompletedListener` implemented in delivery, as a JobRunr job with the tenant id and the project's owner; a project that already has a review is never asked automatically again, so moving it away from Completed and back does not send a second email
- An unanswered request can be sent again by hand, at most once in 24 hours (TOO_MANY_REQUESTS), with the same link
- Not asked automatically when the customer has no email, or has withdrawn marketing consent. A member asking by hand sees a warning in that case, and the request is still allowed. Whether a review request counts as a commercial message under the Unsolicited Electronic Messages Act 2007 is not settled here: it is one message per project, sent only after paid work, and it carries the business's name and contact details; confirm with a lawyer before go-live
- The page asks for 1 to 5 stars (required) and a comment (2000 characters, optional), then thanks the customer. A review can be answered once and cannot be changed by the customer or by a member. An admin can delete it (soft delete, audit logged)
- The project's owner gets REVIEW_RECEIVED. The project page shows the request date, the stars and the comment. There is no list of reviews, no average and no public display in this sprint
- Not in this sprint: sending the customer on to Google reviews, a reminder email for unanswered requests, SMS requests

### Project checklist and sign-off (module delivery, package checklist)

- A project has one checklist, made the first time somebody opens it, by copying the business's default items (settings: up to 30 items of 200 characters; new businesses start with five: equipment on site, installed as quoted, tested in front of the customer, site left clean, use and maintenance explained). Later changes to the defaults do not change existing checklists
- Whoever may open the project can add, rename, remove and tick items. The list is saved as a whole with the project's checklist version (like the lifecycle stages). A project without a saved checklist shows the default items with version 0; the first save makes the checklist
- Signing off needs at least one item, every item ticked, the signer's name (1 to 200 characters) and a drawn signature. The member opens "Customer signature" on their own phone or tablet and hands it to the customer. The drawing is a plain canvas in the page (no new dependency) sent as a PNG; the server accepts only a real PNG of at most 300 KB
- The PNG is kept as a file of the project through `activities.spi.ProjectFileService`, so it follows the file rules of ADR 0005 (storage, access, export, purge) and shows in the project's files. The checklist stores the signer's name, the time and the member who collected it, and a NOTE activity "Checklist signed off" is saved on the project
- After sign-off the checklist is read-only. The member who collected the signature, or an admin, can reopen it: the signature file is hidden, the sign-off is cleared and the audit log records CHECKLIST_REOPEN (ids only). Signing is logged as CHECKLIST_SIGN
- Completing a project does not require a signed checklist in this sprint

### Module layout

- Quote answer: in `sales.quote` (public controller, service, token column), because accepting writes the quote, the lead and the project in one transaction
- New module `delivery` with packages `checklist` and `review`, and `delivery.spi.DeliveryPersonDataService` for the privacy export and purge. It may use shared, tenancy, settings, sales, activities and messaging. `compliance` may use it. New interfaces: `sales.spi.QuoteAnsweredListener`, `sales.spi.ProjectCompletedListener`, `activities.spi.ReviewNotificationService`, `activities.spi.ProjectFileService` (part 2), `messaging.spi.MemberEmailService`, `tenancy.spi.ActingMemberService`

## Alternatives considered

- Customer accounts or a portal: much more to secure and support, for a few clicks a year per customer
- Ask for a review by SMS: the SMS sender is still unresolved (Sprint 12)
- Typing the name only instead of a drawn signature: weaker proof for work that is signed off on site, and the prototype agreed on a drawing
- A signature library: one small canvas does it; no dependency
- Checklist items as rows of a settings table: a list of short texts copied into each checklist needs no references, so it stays a column of the tenant settings

## Consequences

- Tokens in paths: keep them out of the proxy's access logs and out of the application logs (the Sprint 12 and 13 go-live notes already say so)
- A customer who opens a quote link on a forwarded email can answer for the customer; the name and tick make that visible, and the link can be replaced by sending a new quote
- The customer's name, signature and review comment are personal information: they are part of the customer's export and purge (`DeliveryPersonDataService`, files of the project, the quote's answer fields)
- No new dependency. Two migrations: V14 (quote answer, reviews, auto-review switch) for part 1 and V15 (checklists, default items) for part 2
