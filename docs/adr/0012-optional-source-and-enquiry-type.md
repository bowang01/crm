# 0012 Optional source and enquiry type

- Date: 2026-12-22
- Status: Accepted

## Context

- Until now a lead needed an enquiry type and a source, and a customer needed a source. Only the new-lead, edit-lead and new-customer requests and the CSV import enforced this, plus NOT NULL on customers.source_id and leads.source_id; projects and customers already allowed no enquiry type
- In the pool this blocked one-click claiming: an enquiry that names no type could only become a lead through the form. ADR 0011 worked around it with a default enquiry type per source, required for automatic assignment. A platform that brings many kinds of job then gives every lead the same, often wrong, type
- At first contact the kind of job is often not known yet
- The source was required because AGENTS.md said every record must hold where its data came from, as a privacy rule. The Privacy Act 2020 has no such rule. IPP3A (in force from 1 May 2026) asks an agency that collects personal information from somebody other than the person to take reasonable steps to tell the person, with exceptions. It does not ask for a source field

## Decision

- The enquiry type of a lead is optional, when it is created and when it is changed. A lead without one shows "—"; reports and campaign filters on enquiry type simply do not match it
- The source of a customer and of a lead is optional, also in the CSV import. Once set it still cannot change. A lead from the pool always has the enquiry's source, and pool enquiries keep a required source
- Without a source the data counts as given by the person, so the privacy notice is NOT_REQUIRED. Data from somebody else is recorded by choosing a source marked as collected by somebody else, which makes the notice PENDING as before
- Every open pool enquiry can be claimed in one click. The lead gets the enquiry's type, else the source's default, else none
- A source's default enquiry type is optional for MANUAL and AUTO; AUTO needs only the member (and a website or platform source)
- The columns change in V17, which was not committed yet: customers.source_id and leads.source_id become nullable, and ck_lead_sources_auto no longer asks for the default type

## Consequences

- Claiming no longer depends on the source settings, and the pool page shows the same buttons for every enquiry: Claim and Convert to lead
- Leads and customers can lack a source or a type, so lists and reports must handle the empty value; queries join lead_sources with a left join
- Fewer records hold where their data came from. A business that needs it chooses the source; the privacy notice still follows a third-party source
- Supersedes the parts of ADR 0011 that require a default enquiry type for automatic assignment and that send an enquiry without a type to the new-lead form
