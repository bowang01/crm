# 0003 Package layout inside a model

- Date: 2026-12-18
- Status: Accepted. Refines 0001, decision 9 (Structure)

## Context

- 0001 puts each model in one package (e.g. sales.lead) holding its entity, controller, service, queries, repository and records, all flat
- Developers used to layered Spring projects asked whether a model package should also be split by layer (controller/, service/, repository/, entity/, dto/) to make it easier to read
- Java has no visibility between a package and its sub-packages. Splitting a model by layer would make its repository, its entity methods meant only for the service, and its internal constructors public. Any code in any module could then inject a repository and skip the service, with its access-scope checks and business rules. In a multi-tenant CRM that is the path to reading or changing data the user may not see
- A model holds about 6 to 10 files. Class names already say what each file is (Controller, Service, Queries, Repository; ArchitectureTests checks the names), and sorted by name they sit next to each other
- Request and response records are usually the largest group of files in a model, and they have to be public anyway, because the controller and the generated OpenAPI spec use them

## Decision

- A model package stays flat, as in 0001, with one exception: a dto sub-package for the public records the API takes and returns (names end in Request or Response)
- Records used only inside the model, such as a row selected by a query, stay in the model package and are not public
- No other sub-packages inside a model (no controller/, service/, repository/, entity/)
- ArchitectureTests checks that Request and Response records sit in a dto package and that dto packages hold only records

## Consequences

- Repositories and entity internals stay package-private, so the compiler, not only a test, stops other code from skipping the service
- The model folder shows the classes that hold logic; the many small records are one level down
- Changing a field still touches one folder plus its dto sub-folder
- The tree in docs/architecture.md and the /new-crud-module skill show this layout
