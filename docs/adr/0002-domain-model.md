# 0002 Domain model: customers, leads, projects and tenant settings

- Date: 2026-12-18
- Status: Accepted

The business rules themselves are in docs/domain-model.md and the tables in docs/database-schema.md. This record explains why the model looks the way it does.

## Context
- The target businesses are New Zealand trades and service companies that quote for a job, win it and then do the work
- Four rounds of the clickable prototype (prototype/README.md) were tried with them
- For them an enquiry is followed up, quoted, and won or lost; a classic B2B split into leads and opportunities does not match how they work. After winning there is work to plan and finish
- Their customers are people. The company is only a detail; nobody needs several contacts per customer
- Businesses differ in their steps (lead stages, project statuses, customer statuses), in what their staff may do, and in what they sell

## Decision

### Leads run from enquiry to outcome
- There is no separate opportunity. A lead runs from the first contact to Won, Lost or Disqualified, and carries the quote amount and the expected close date
- The open stages of a lead are set up by each tenant. Won, Lost and Disqualified always exist, because winning, win rates and reports depend on them
- Closing a lead with a quote is Lost; without a quote it is Disqualified. Only Lost counts as a lost deal
- A manager-level user can correct the stage of a lead to fix a mistake; the correction is recorded in the stage history and the audit log

### Projects
- Winning a lead creates a project in the same transaction and moves the customer to the "won" customer status
- A project can also be created on its own for a customer
- Project statuses are set up by each tenant; Completed always exists. A project can move to any status

### One customer table
- A customer is always one person; company name is an optional detail
- Everybody the business knows is a customer, also somebody who only asked something (Enquiry only). Such a customer has no owner and every member can follow up
- The first lead or project of a customer gives it an owner and a customer status
- A lead keeps the person's details as they were given, so a closed lead still reads correctly after the customer changes or is deleted

### Roles are set up per tenant
- Each tenant has its own roles, starting with Sales rep, Manager and Admin
- A role sets the access scope (own, team, all), for whom its members may create leads, to whom they may hand over work, and switches for the pool, campaigns, stage corrections, deleting, business settings and members
- Admin is fixed: it can do everything and cannot be changed or deleted. Only an admin changes roles or makes somebody an admin

### Tenant settings
- Each tenant keeps its company profile (shown on quotes), GST registration, quote and invoice numbering, lead sources, enquiry types, a price list with standard quotes, and the three lifecycles
- A tenant that is not registered for GST charges none

### Phases
- Phase 1: sign-in and tenancy, roles, teams, members, settings, customers, leads, quotes, projects, activities, tasks, meetings (in the CRM only), files, notifications, privacy requests, imports
- Phase 2: the pool fed by website forms and platforms, the email inbox, email and SMS sending with templates, campaigns with segments and marketing consent, Xero invoices, Outlook calendar and Teams links, project checklists with signatures, reviews, the page where a customer accepts a quote

## Consequences
- Stage, status and role values are data of the tenant, not Java enums. The domain works with the fixed outcomes (WON, LOST, DISQUALIFIED, COMPLETED) and the order of the stages; the frontend reads the stages from the API instead of a generated enum
- The access scope comes from the member's role row, which is loaded with the membership on every request
- Customers without an owner are visible to every member; the scope filter needs that case
- Customers, leads, quotes and projects form one backend module (sales), because winning a lead writes the lead, the project and the customer in one transaction
