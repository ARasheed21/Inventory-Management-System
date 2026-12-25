# Real quality gates

## Status

Accepted

## Context

The application runs on PostgreSQL, but tests only used H2. Under `dev` Hibernate changed the tables, elsewhere they
had to be made by hand, and H2 had two copies of the schema. The 95% coverage rule for the domain was not checked (it
was 73%), nothing ran on GitHub, and most routes answered at two addresses.

## Decision

- **Flyway owns the schema on every profile** and Hibernate only validates it. A database without migration history is
  taken over as version 1, the schema from before stock reservations, and upgraded from there.
- **The same tests run on both databases**: H2 by default, PostgreSQL 16 from Testcontainers when `TEST_DB_URL` says so.
  GitHub Actions does the latter for every push and pull request.
- **`mvn verify` fails below 95% line coverage of the domain.** Unused domain classes were deleted, not tested.
- **CI fails when the committed API contract differs** from the one the code produces.
- **`/api` comes from the context path only.** Controllers do not repeat it.

A few extra PostgreSQL tests next to an H2 suite were rejected, as most queries would stay unproven. PostgreSQL only was
rejected, as every local test run would need Docker.

## Consequences

- SQL in migrations and fixtures must run on both databases.
- A released migration is never edited. A mistake is fixed by the next one.
- Once all known old databases are upgraded, `baseline-on-migrate` should be switched off. While it is on, a database that
  loses its history table is taken over as version 1 again.
- A non-empty database that is not ours would also be taken over as version 1. It then fails to migrate or validate.
- CI does not block merging until the owner makes it a required check on GitHub.
