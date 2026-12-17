# 0001 Initial architecture

- Date: 2026-12-12, backend rows updated 2026-12-17
- Status: Accepted

This record holds every decision made before development started. Later decisions get their own file, starting at 0002, in the same format (Context, Decision, Consequences). Never rewrite an accepted record; add a new one that supersedes it.

## Context
- A multi-tenant SaaS CRM for businesses in New Zealand: accounts, contacts, opportunities, activities and tasks
- Built by one developer, mostly with AI coding agents, so conventions must be explicit and written down once (in docs/)
- Hosting must fit the existing Hostinger account and stay cheap at the start

## Decision

### Product
| Area | Choice | Why |
| --- | --- | --- |
| Product type | Multi-tenant SaaS; each customer business is a tenant | One deployment serves all customers |
| Market | New Zealand: en-NZ, NZD, GST 15%, Pacific/Auckland (per-tenant setting) | Target market |
| UI language | English, all text through react-i18next | NZ market; more languages later without code changes |
| Privacy | New Zealand Privacy Act 2020, incl. IPP3A (from 1 May 2026) | Legal requirement; shapes logging, contact source and data purge rules |

### Stack and libraries
| # | Area | Choice | Why |
| --- | --- | --- | --- |
| 1 | Frontend | React + TypeScript, built with Vite (SPA) | Largest ecosystem; no SSR needed for a signed-in app; static output for nginx |
| 2 | Routing | React Router | Most widely used, well known to AI agents |
| 3 | UI library | Ant Design | Strong tables and forms, which a CRM is made of |
| 4 | Server data | TanStack Query | Caching, loading/error state and refetching without hand-written code |
| 5 | API types and client | Generated with orval from the OpenAPI spec that springdoc-openapi writes | Frontend and backend are different languages; generation keeps contracts in sync at compile time |
| 6 | Client-only state | Zustand | Small and simple; server data stays in TanStack Query |
| 7 | Backend | Java 21 (LTS) / Spring Boot 4.2 with Spring MVC controllers, built with Maven | Stable, widely used platform; controllers keep many CRUD endpoints uniform |
| 8 | Backend structure | Clean Architecture with one Maven module per layer (crm-api, crm-application, crm-domain, crm-infrastructure), divided into business modules: docs/architecture.md | Business rules stay in the domain and cannot be bypassed; a wrong dependency between layers does not compile; ArchUnit checks the business modules |
| 9 | Data access | Spring Data JPA / Hibernate; JdbcClient with hand-written SQL for complex reports; Flyway for schema changes | Hibernate filters add the tenant condition; plain SQL is clearer for reports; migrations are reviewed SQL files |
| 10 | Validation | Jakarta Validation (Hibernate Validator) | Rules sit on the request records; part of the Spring ecosystem |
| 11 | Sign-in | Spring Security, session cookie with the session stored in PostgreSQL (Spring Session JDBC), Microsoft and Google login | NZ businesses mostly use Microsoft 365 or Google Workspace; no per-user fees; a deployment does not sign users out |
| 12 | Logging | Logback with Spring Boot's structured logging | Structured logs; no personal data in logs |
| 13 | Background jobs | JobRunr with PostgreSQL storage | Retries and dashboard; a job runs once even with several API instances |
| 14 | Testing | JUnit + Testcontainers (real PostgreSQL), ArchUnit; Vitest + Testing Library. Spotless for formatting | Cross-tenant isolation tests need a real database |
| 15 | Database | PostgreSQL | Free, capable, row-level security available as a later second guard |
| 16 | Billing | Stripe, later | Supports NZD and NZ businesses |

### Data and tenancy
| Area | Choice | Why |
| --- | --- | --- |
| Tenant isolation | Shared database and schema, TenantId on every business table, enforced by Hibernate filters and by foreign keys that include the tenant | Cheapest and simplest to run; the common SaaS approach |
| Tenant identification | From the signed-in user; one app URL | Simplest; subdomains can come later |
| Access scope | Own / team / all records inside a tenant | Covers sales rep, manager and admin; RBAC can come later |
| Money | BigDecimal / numeric(18,2), currency code, default NZD | No floating-point errors; quotes show amounts with and without GST |

### Repository and delivery
| Area | Choice | Why |
| --- | --- | --- |
| Repository | One repo: apps/web and apps/api; no shared packages/ | Features change both sides; one PR shows everything. The languages differ, so nothing is shared as code |
| Containers | Docker; docker compose for local dev and production | Same environment everywhere |
| Hosting | One Hostinger KVM VPS: Caddy (HTTPS) + nginx (web) + api + PostgreSQL; data center not chosen yet | Existing provider, low cost. Hostinger VPS has no NZ/AU location; nearest are Malaysia and Indonesia |
| CI/CD | GitHub Actions → GitHub Container Registry → SSH to VPS → docker compose pull/up | Code is on GitHub; the VPS only pulls images |
| Backups | Nightly pg_dump copied off the VPS + VPS snapshots; restores tested | Single server, so backups must live elsewhere |

## Consequences
- Every table, index, query, background job and test must account for TenantId; a missing filter leaks data between customers. Hibernate filters skip native SQL, and skip loading by id unless applyToLoadByKey is set
- Spring Boot supports each minor version for about a year, so plan an upgrade every year
- The frontend client must be regenerated after any API change
- One server means no high availability; a VPS outage stops the service. Revisit when uptime commitments matter
- Data is stored outside New Zealand; the privacy policy must say where. Customers needing NZ or AU hosting would mean moving to AWS (ap-southeast-6), Azure New Zealand North or an Australian region
- We run PostgreSQL ourselves: updates, backups, monitoring and disk space are our job
