# API conventions

- Paths: /api/v1/<plural-resource>, e.g. /api/v1/accounts
- JSON: camelCase properties
- Enum values: upper case with underscores, the same as in Java and in the database, e.g. SALES_REP
- Single resource: return the resource object
- Lists: { items, page, pageSize, total }
- Pagination: page (starts at 1), pageSize (default 20, max 100)
- Times: ISO 8601 with offset, stored in UTC
- Errors: RFC 9457 Problem Details (application/problem+json), with an extra `code` field from the table below. VALIDATION_FAILED also has `errors`: a list of messages per field
- Concurrent edits: resources that can be edited return `version`; an update must send back the version it was based on
- The OpenAPI spec is generated from the Spring Boot controllers by springdoc-openapi and is the single source of truth for the frontend client

## Error codes
| Code | HTTP | Meaning |
| --- | --- | --- |
| VALIDATION_FAILED | 400 | Request validation failed |
| UNAUTHORIZED | 401 | Not signed in, or the session is no longer valid |
| INVALID_CREDENTIALS | 401 | Wrong email or password, or the user is locked or deactivated. Always the same response |
| FORBIDDEN | 403 | The user's role does not allow this action; never used for a single record |
| TENANT_REQUIRED | 403 | Signed in, but no tenant has been chosen yet |
| NOT_FOUND | 404 | Record does not exist, was deleted, or is outside the user's tenant or access scope. Always the same response, so it does not reveal that the record exists |
| CONFLICT | 409 | State conflict, e.g. invalid opportunity stage transition |
| CONCURRENCY_CONFLICT | 409 | Someone else changed the record after it was read |
| DUPLICATE_EMAIL | 409 | Another contact in the tenant already uses this email |
| ACCOUNT_HAS_OPEN_OPPORTUNITIES | 409 | The account cannot be deleted while it has open opportunities |
| INDIVIDUAL_HAS_ONE_CONTACT | 409 | A contact cannot be added to or deleted from an individual customer |
| PRIMARY_CONTACT_REQUIRED | 409 | Another contact must be made primary before this one can be deleted |
| LEAD_CLOSED | 409 | The lead is already converted or disqualified and cannot change |
| INTERNAL_ERROR | 500 | Unexpected error |
