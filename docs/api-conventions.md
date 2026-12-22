# API conventions

- Paths: /api/v1/<plural-resource>, e.g. /api/v1/customers
- JSON: camelCase properties
- Enum values: upper case with underscores, the same as in Java and in the database, e.g. DISQUALIFIED
- Values a tenant sets up (lifecycle stages, roles, lead sources, enquiry types) are not enums: they are referenced by id and come from their own endpoints. A stage carries its fixed `outcome` (WON, LOST, DISQUALIFIED, COMPLETED or null), which is what the frontend checks
- Single resource: return the resource object. Files are the exception: GET /api/v1/quotes/{id}/pdf answers application/pdf as an attachment
- Lists: { items, page, pageSize, total }. Exceptions: the lifecycle stages of one kind are one ordered set of a few rows and come as a plain array; the lead board (GET /api/v1/leads/board) and the project board (GET /api/v1/projects/board) return one column per stage with its count, total and first cards, and the next cards come from the paginated lead list
- Pagination: page (starts at 1), pageSize (default 20, max 100)
- Times: ISO 8601 with offset, stored in UTC
- Errors: RFC 9457 Problem Details (application/problem+json), with an extra `code` field from the table below. VALIDATION_FAILED also has `errors`: a list of messages per field
- Concurrent edits: resources that can be edited return `version`; an update must send back the version it was based on
- The OpenAPI spec is generated from the Spring Boot controllers by springdoc-openapi and is the single source of truth for the frontend client

Campaign scheduling returns HTTP 409 for the following conditions.

- `CAMPAIGN_CONTENT_REQUIRED` when the subject, message or future send time is missing.
- `CAMPAIGN_CONTACT_REQUIRED` when the company profile has no contact details.
- `CAMPAIGN_SENDER_UNAVAILABLE` when broadcast email or its public HTTPS address is unavailable.
- `CAMPAIGN_SEND_IN_PROGRESS` when queued recipients still use the current campaign content.

## Error codes

| Code                   | HTTP | Meaning                                                                                                                                                     |
| ---------------------- | ---- | ----------------------------------------------------------------------------------------------------------------------------------------------------------- |
| VALIDATION_FAILED      | 400  | Request validation failed                                                                                                                                   |
| UNAUTHORIZED           | 401  | Not signed in, or the session is no longer valid                                                                                                            |
| INVALID_CREDENTIALS    | 401  | Wrong email or password, or the user is locked or deactivated. Always the same response                                                                     |
| FORBIDDEN              | 403  | The user's role does not allow this action (a missing role switch or reach); never used to hide a single record                                             |
| TENANT_REQUIRED        | 403  | Signed in, but no tenant has been chosen yet                                                                                                                |
| NOT_FOUND              | 404  | Record does not exist, was deleted, or is outside the user's tenant or access scope. Always the same response, so it does not reveal that the record exists |
| CONFLICT               | 409  | State conflict without a code of its own, e.g. a lead stage that is not the next one                                                                        |
| CONCURRENCY_CONFLICT   | 409  | Someone else changed the record after it was read                                                                                                           |
| DUPLICATE_EMAIL        | 409  | Another customer in the tenant already uses this email                                                                                                      |
| CUSTOMER_HAS_OPEN_WORK | 409  | The customer cannot be deleted while it has open leads or unfinished projects, also those of colleagues                                                     |
| LEAD_CLOSED            | 409  | The lead is won, lost or disqualified and cannot change                                                                                                     |
| LEAD_WON               | 409  | A won lead cannot be corrected or deleted, because its project exists                                                                                       |
| QUOTE_REQUIRED         | 409  | The lead needs a quote for this stage or for Lost                                                                                                           |
| NAME_TAKEN             | 409  | Another stage, lead source, enquiry type, service or standard quote of the tenant already has this name (case ignored)                                      |
| TOO_MANY_REQUESTS      | 429  | Too many enquiries were sent to a public intake address in a minute (docs/adr/0006-pool-intake.md), a public quote or review page got too many requests (ADR 0010), a review request was repeated within a day, or a business reached its SMS limit (ADR 0007) |
| FILE_TOO_LARGE         | 413  | An uploaded file is bigger than 20 MB (or a photo has more than 50 million pixels)                                                                          |
| FILE_TYPE_NOT_ALLOWED  | 415  | The type of an uploaded file is not on the list (docs/adr/0005-file-storage.md), or the file is not what its extension says                                 |
| IN_USE                 | 409  | A stage, role, team, lead source, enquiry type or service that is in use cannot be deleted                                                                  |
| ONLY_ADMIN             | 409  | The only admin cannot change their own role                                                                                                                 |
| CANNOT_DEACTIVATE_SELF | 409  | Members cannot deactivate themselves                                                                                                                        |
| INTEGRATION_NOT_CONFIGURED | 503 | Connecting an outside service (Outlook, Xero) is not possible because the server has no token key or no app settings for it (docs/adr/0009) |
| XERO_NOT_CONNECTED | 409 | An invoice cannot be made or tried again because the business has no working Xero connection (docs/adr/0009) |
| INTEGRATION_NOT_CONFIGURED | 503 | Connecting an outside service (Outlook, Xero) is not possible because the server has no token key or no app settings for it (docs/adr/0009) |
| INTERNAL_ERROR         | 500  | Unexpected error                                                                                                                                            |
