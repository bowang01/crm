# CRM prototype

A clickable prototype to agree on navigation, page layout and the difficult flows before the real frontend is written. It has no backend, all data is invented, and changes are kept in the browser only.

It is thrown away afterwards: do not copy code from here into apps/web. The English texts in src/en.ts can be reused.

## Start
From the repo root:

    docker compose up -d --build prototype

Then open http://localhost:8090. Stop it with `docker compose stop prototype`; a plain `docker compose stop` leaves it running.

To open it from another computer in the same network, set `PROTOTYPE_BIND=0.0.0.0` in the shell before starting it and use the IP address of the computer.

## Round 1
- Navigation, switching business, notifications
- Customers are everybody the business knows, from any source, also people who only asked something. Until they have a lead nobody owns them and everyone can follow up. Enquiries in the pool are customers from the start, matched by email or phone
- Customers: one menu and one list of everybody the business knows. A customer is always a person; the company is an optional detail. Somebody without a lead shows as Enquiry only. A business cannot change this
- Leads: list, new lead, detail page with stages (New, Contacted, Quoted, Negotiation, Won, Lost, Disqualified), quote with GST, correction by a manager or admin. There are no separate opportunities
- Winning a lead creates the project and makes the account active
- Pool: enquiries with phone number and type, from the website or a third-party platform. Creating a lead opens the new lead form with the details filled in; a manager or admin can choose another owner
- Leads as the first version of a project: name, enquiry type, description, site address, wanted date and quote move on to the project. A new enquiry from an existing customer is a new lead of that account
- Inbox: emails received, linked to a customer or lead by address, or turned into a new lead
- Projects: work for a customer, created by winning a lead, or on its own
- Campaigns: scheduled marketing by email or SMS to segments of customers. A segment is for customers, people who only asked something, or everyone, with conditions such as the last completed project, first contact, source and type of work. Consent is kept per channel, and the numbers show who is left out and why
- Settings: personal settings for everyone, business settings for admins

## Round 2
- Home: open quotes, quotes won this month, the pool, open quotes by stage, leads that need follow-up, and tasks due today. The figures cover own, team or all leads, depending on the role
- My tasks: the user's own tasks, grouped by overdue, today, next 7 days, later and no due date
- Activity and tasks are added on the lead, project or customer they belong to. There is no general button for them
- Customers: list, detail page with leads, activity and tasks, add and edit. A new lead can start from a customer
- Settings (admin): Lead, Project and Account lifecycle. Steps can be added, renamed, reordered, coloured and deleted; Won, Lost, Disqualified and Completed are fixed. A lead step can ask for a quote. The labels Returned and Resurrected are worked out by the system

## Round 3
- Meetings on leads and projects: a site visit, Teams meeting or phone call, with time, duration, invited people and notes. They go into the Outlook calendar, which gives Teams meetings a link. Outlook and Teams are only pretended here
- Lead and project pages have a bar with actions on the right: activity, email, SMS, call, note, meeting, Xero invoice and download. Email, SMS and Xero are only pretended; each is saved as activity
- Lead, project and customer pages show everything on one page: the details on top, the rest as blocks below. Activity in the bar opens the whole record of emails, SMS, calls, visits and notes
- Files and photos on leads and projects. The browser keeps only a small copy of a photo, and only the name of other files
- Quotes: built from standard services or line by line. The customer page is opened from the Quotes panel; accepting there wins the lead and creates the project
- Invoices show draft, awaiting payment, paid or overdue. Refresh pretends that time has passed: the newest unpaid invoice moves one step on. Overdue invoices show on Home and can get a reminder
- Email and SMS templates, edited in Settings by an admin
- Notes can mention colleagues with @, who get a notification. Only those who may open the record can be chosen
- Hand over a lead, project or account with a note; open tasks and meetings move along. For an account the open leads and projects can go too
- Projects have a checklist that the customer signs, and ask for a review when they are completed
- Home has a large calendar of the user's own meetings, by day, week, month or year. A click on an empty time or day schedules a meeting
- Home shows today's meetings and those that still need a result. The result is saved as activity
- My settings: connect or disconnect the Outlook calendar. Without it, meetings stay in the CRM only

## Round 4
- Settings, Members (admin): invite by email, change role or team, deactivate and reactivate. Records move to the new team with their owner. Deactivating asks who gets the work. The only admin cannot change role, and nobody can deactivate themselves. Invitations are only pretended, so an invited person stays invited
- Settings, Teams (admin): add, rename and delete. A team with members cannot be deleted, and a team without a manager is marked
- Settings, Roles and permissions (admin): each business decides what its roles can do, and can add, rename and delete roles. Changes work at once on the pages. Admin is fixed and can do everything. Only an admin changes roles or makes somebody an admin. Harbourline has a role of its own, Office assistant. The domain model still describes three fixed roles
- Settings, Lead sources (admin): add, edit, hide and delete the sources a business works with. A website form or third-party platform delivers enquiries to the pool, and shows the form code or forwarding address it needs (pretended). A source marked as collected by someone else asks for a privacy notice. A source in use can be hidden, not deleted
- Settings, Company profile, Enquiry types, Price list and Quotes and invoices (admin): each business enters who it is, what customers ask for, what it sells and how quotes and invoices are numbered. Standard quotes are made from the price list. A business that is not registered for GST charges none: Southern Sign Works shows this
- Settings, Templates: email and SMS templates in a tab each
- Settings has a second menu next to the main one, and pages use the whole window without margins

## Look and feel
- Built with Mantine, the component library planned for apps/web (docs/adr/0003-mantine-ui-library.md). Colours, radius and component defaults are in the theme in src/main.tsx; src/ui.tsx and src/forms.tsx hold the shared pieces
- White side menu that folds to icons, and a top bar with search (Ctrl K), New and the user menu on every page
- For desktop browsers only, and forms check only required fields. The real frontend adds the phone layout and the full checks
- Leads and projects open as a board, with a table as the other view. A project can be dragged to any status. A lead can be dragged to the next stage or to Won, with the same rules as the buttons on the lead
- Records show the key facts under the title, the main content in tabs, and people and tasks on the right

Leads without opportunities (agreed on 17/12/2026), the pool, inbox, projects and campaigns are not in the requirements, the domain model or the database schema yet.

Buttons for forms that come later show a short message instead.

## The striped bar
It belongs to the prototype, not to the product.
- View as: sales rep, manager or admin, to compare what each one sees and can do
- Page state: shows the loading, empty and error states
- Reset data: starts again with the original data

## Things to try
1. Josh Taupo (lead) called: plan a site visit for next week, add a quote, then win the lead.
2. Open Carla Nunes in Customers: she only asked something. Create a lead and see her status change.
3. Grant Hollis (lead) belongs to the account of a colleague, which the sales rep cannot open. Try it as the rep, then as the manager.
4. Mark a quoted lead as lost, then correct the stage as the manager.
5. An existing customer asks for something new: create the lead from the customer page.
6. Delete an account that has open leads or unfinished projects.
7. Complete a task on Home and undo it.
