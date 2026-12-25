# Real quality gates (phase 3) design

Status: waiting for approval

## Why

The project relies on checks that do not run. Tests only use H2 while the app runs on PostgreSQL, nothing runs on
GitHub, coverage is not enforced, and the database is changed by Hibernate or by hand. The gate for this phase is:
**CI green against PostgreSQL**.

## How it works today

- `dev` lets Hibernate change the tables. Other profiles need them made by hand. H2 has two copies of the schema.
- Testcontainers is in the build file but no test uses it.
- The constitution demands 95% line coverage of the domain layer. A report is produced, nothing checks it, and the
  real figure is about 74%.
- The app lives under `/api`, and most controllers also map `/api/...`. So `/api/orders` and `/api/api/orders` both
  work, and the contract lists every route twice. The audit history and `info` exist only under `/api/api/...`, so the
  README's audit example does not work.

## Approaches for testing on PostgreSQL

| | How | Trade-off |
|---|---|---|
| **A. Same tests, two databases (recommended)** | H2 on the PC by default, PostgreSQL on GitHub | Everything is proven on the real database, and the PC needs no Docker. Fixtures must work on both |
| B. A few extra PostgreSQL tests | The rest stays on H2 | Less work, but most queries stay unproven |
| C. PostgreSQL only | Remove H2 | Simplest rule, but every local test run needs Docker and its disk space |

## Design

1. **Migrations.** Flyway owns the schema on every profile, tests included, and Hibernate only validates it.
   - `V1` is the schema as it was before stock reservations. `V2` adds the reserved count and fills it from pending
     orders, so it replaces the manual script of phase 2.
   - An existing database is taken over at version 1 and then gets `V2`. `V2` also works where the script already ran.
   - Both H2 schema files and `docs/sql/` are removed.
2. **PostgreSQL tests.** The test database address can be switched. On GitHub it is a PostgreSQL 16 started by
   Testcontainers; the same command works on a PC with Docker. One test upgrades a database from `V1` with a pending order.
3. **Coverage.** The build fails when line coverage of `domain` drops below 95%. To get there honestly, unused
   `Customer`, `OrderAggregate` and `OrderDomainService` are deleted, and the remaining rules get tests.
4. **CI.** GitHub Actions runs on every push and pull request: Java 21, all tests on PostgreSQL, the coverage check,
   and a check that the committed OpenAPI contract matches the code.
5. **One address per route.** The app keeps `/api` as its base and controllers drop the second one. The contract lists
   each route once, with the server address `http://localhost:8080/api`.

## API changes

- **Breaking:** `/api/api/...` stops working. `/api/orders`, `/api/products` and so on stay as they are.
- The audit history moves to `/api/admin/audit/...`, the address the README already gives, and `info` to `/api/info`.
- In the contract, paths lose the duplicate `/api` entries. A generated client must use the `/api` base address.

## Tests

- The existing suite passes on H2 and on PostgreSQL, including the concurrency tests of phase 2.
- An empty database and an upgraded one both start with validation on.
- Requests through the real `/api` base: each route answers once, `/api/api/...` gives 404, access rules are unchanged.

## Not included

Deployment, a Dockerfile, new features, and making CI mandatory for merging (a GitHub setting for the owner).
