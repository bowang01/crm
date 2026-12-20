# 0006 Pool intake

- Date: 2026-12-20
- Status: Accepted

## Context

- Phase 2 starts with the pool: enquiries that come from a website form or a third-party platform and that nobody owns yet. A member takes one by creating a lead from it
- Enquiries arrive from outside, with no signed-in user, so the endpoint is public. It must still put every enquiry in the right tenant, and must not be an easy way to fill the database or to read data
- Options for telling the CRM which tenant and source an enquiry belongs to:
  - A random key in the address, one per source (chosen)
  - A signed request (HMAC) per source: safer against a leaked address, but a plain website form cannot sign, so it would need a server on the customer's side
  - Sending the enquiry as an email to a forwarding address: needs mailbox reading, which is Sprint 12 (inbox)

## Decision

- Each lead source of kind WEBSITE or PLATFORM gets a random key (`lead_sources.intake_key`, 32 random bytes, URL-safe, unique across tenants). The intake address is `POST /api/v1/public/enquiries/{key}`. The key decides the tenant and the source; nothing about the tenant comes from the request body
- The key can only add enquiries to the pool of its source. It cannot read anything, so it is stored as it is and shown again in the settings (hashing would only be needed for a secret that can read or change data). A member who changes the settings can replace it; the old address stops working at once. A hidden source, or a key nobody has, is answered 404 with the same body
- The body is JSON: name, email, phone, company, message, type (the name of one of the tenant's enquiry types, case ignored; an unknown name is ignored), detail (up to 300 characters, e.g. the page) and `website` (the honeypot). A form-encoded body works too, so a plain HTML form can post. Needs a name and an email or phone. Fields are trimmed and limited in length (checked after the honeypot, so a robot gets the same answer); the request body is limited to 20 KB, and a request that does not declare its length is refused, because its size is not known before it is read
- Honeypot: a hidden input called `website` that people never see. A robot fills it. When it has any value the submission is answered 202 like a normal one and nothing is stored
- Rate limit, in memory (one API instance, no new dependency): 60 enquiries a minute per source, 30 a minute per source and IP address, and 20 a minute per IP address for keys that do not exist; over the limit the answer is 429. The address is never a limit of its own for a valid key: until the proxy forwards the real address (the pre-production list in docs/architecture.md) every request seems to come from the proxy, and one shared limit would let anybody lock out the intake of all tenants. The limit per source is the one that always counts. A request refused for its address does not count against the source. No CAPTCHA now
- The endpoint is outside the session: no cookie, no CSRF token, no sign-in. CORS allows any origin for this one path only, without credentials. Answers carry no personal information and no row id: 202 with an empty body; errors are Problem Details like the rest of the API
- The enquiry is written in the tenant found from the key, through one class in the tenancy module (the only module that may set the tenant, docs/architecture.md); the key lookup across tenants is a reviewed exception to the tenant filter, one plain-SQL query that returns the tenant and the source and nothing else
- Enquiries are stored as received. No customer is matched or created, so a spam enquiry never creates a customer. Matching happens when a member creates a lead from the enquiry, with the rules of leads (docs/domain-model.md)
- The privacy notice status comes from the source at the moment the enquiry arrives (a third-party source gives PENDING, IPP3A)
- The text of a form is personal information: never logged, not even on a rejected request. Logs hold only the status, the source id and the tenant id
- The key is in the path, so the proxies must not write the path of `/api/v1/public/` requests to their access logs (or must mask the key); the application does not log request paths
- Platforms that can only send email are not covered here: they need the inbox of Sprint 12. A platform source can use the same JSON address from a webhook

## Consequences

- A leaked key lets somebody add spam to one source's pool until it is replaced; they cannot read or change anything. The honeypot, the rate limits and the Discard button are the answer to spam
- The in-memory limits reset when the API restarts and are per instance; with several API servers they would have to move to the database or the proxy
- Website owners paste a small HTML form (or a script that posts to the address); the settings page shows it with the key
- Enquiries kept in the pool, taken or discarded, are part of access, correction and purge of a person (docs/domain-model.md)
- Nobody is notified of a new enquiry yet; the home page shows how many are waiting. A notification type can be added later
- Taken and discarded enquiries are kept (with the personal details sent) until a privacy purge removes them; there is no automatic clean-up yet. A discarded spam enquiry stays readable through its id to members who use the pool
- The honeypot field is called `website`; a browser or password manager that fills it for a real person makes that enquiry vanish silently. The name can be changed if that is seen in practice
