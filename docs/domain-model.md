# Domain model

Tables and columns: docs/database-schema.md. This file holds only the business rules. Status and type names are written as a user reads them; code, API and database use upper case, e.g. Qualified is QUALIFIED and Sales rep is SALES_REP.

## Relations
- Tenant 1—N everything below (each customer business is a tenant)
- User N—N Tenant through TenantMembership, which holds the role and team
- Lead converts to an Account and a Contact, and optionally an Opportunity
- Account 1—N Contact
- Account 1—N Opportunity
- Activity links to Lead / Account / Contact / Opportunity
- Task links to Lead / Account / Contact / Opportunity, or to nothing. Its assignee is the owner
- User N—1 Team within each tenant. When a user changes team, team_id on the records they own changes with them

## Opportunity stages
Qualified → Proposal → Negotiation → Won / Lost
- Stages only move forward in order; any stage can move straight to Lost
- Once Won or Lost, the amount can no longer change
- The stage enum and transition rules live only in crm-domain (Opportunity entity). The frontend gets the enum from the generated OpenAPI client; never hard-code stage values elsewhere

## Leads
- A lead is an unqualified prospect and is not an opportunity stage
- Status: New, Contacted, Converted, Disqualified. Converted and Disqualified are final: the lead can no longer be edited. A New lead can be converted directly
- Disqualifying needs a reason
- The source of a lead cannot change after creation
- Converting a lead with a company name creates a Company account; without one, an Individual account. An existing account, and one of its contacts, can be chosen instead
- A new account belongs to the owner and team of the lead, whoever converts it. A new contact and opportunity belong to the owner and team of the account
- An existing contact keeps its details. Only the privacy notice (IPP3A) moves from the lead to the contact, which keeps track of it after the conversion. A pending notice makes the contact pending again, even when the person was told before about other data
- The activities and tasks of a converted lead keep the link to the lead and also get the account and contact. An activity or task of a lead that is not converted yet links to nothing else

## Customer types
- Account type is Company or Individual
- An Individual account has exactly one contact, created with it, which holds the personal details

## Contacts
- A contact always has the owner and team of its account, whoever adds it. Changing the owner of an account must change its contacts too
- An account with contacts has exactly one primary contact. The first contact becomes primary; making another one primary replaces it
- The primary contact can be deleted only when it is the last one
- The contact of an Individual account cannot be deleted on its own, and no second one can be added. Renaming one renames the other
- The account and source of a contact cannot change after creation
- Data from a third party (Referral, PurchasedList) starts as "notice needed" until a user marks the person as notified (IPP3A)

## Data access scope (inside one tenant)
- Sales rep: only records they own (OwnerId)
- Manager: records of their team (TeamId)
- Admin: everything in the tenant
- Enforce the tenant and the scope with query filters plus explicit checks on writes, see docs/architecture.md

## Deleting
- Deleting is always a soft delete. Only the privacy purge physically removes rows
- An account with open opportunities cannot be deleted; the user is told to close them first
- Deleting an account also soft-deletes its contacts, opportunities, activities and tasks with the same deleted_at, so they can be restored together
- A converted lead cannot be deleted, because it shows where the customer came from. Deleting any other lead also soft-deletes its activities and tasks
- Deleting a contact keeps its activities and tasks, because they are part of the account's history
