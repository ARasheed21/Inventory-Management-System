# Real quality gates Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Every push is proven on PostgreSQL, the schema is versioned, domain coverage is enforced, routes exist once.

**Architecture:** Flyway owns the schema everywhere and Hibernate validates it. The same test suite runs on H2 by
default and on a Testcontainers PostgreSQL when `TEST_DB_URL` says so. GitHub Actions runs `mvn verify` that way.

**Tech Stack:** Spring Boot 3.5.16, Flyway (version from Boot), Testcontainers, JaCoCo, GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-25-quality-gates-design.md`

## Global Constraints

- PostgreSQL 16, Java 21, domain line coverage at least 95%.
- An existing database is taken over at version 1. `V2` must work with and without the phase 2 script.
- `/api` stays the base address. Local tests need no Docker.

## Review Focus

1. A database Hibernate created, with pending orders and no reserved column: upgraded, count correct (Task 1).
2. A database where the reserved column exists but is 0: count corrected (Task 1).
3. Audit history and `info` at their new addresses keep their access rules (Task 3).
4. A changed API without a regenerated contract: CI fails (Task 4).
5. Expired reservations read back at the right time on both databases (Task 1).

### Task 1: Migrations

**Files:** create `src/main/resources/db/migration/V1__initial_schema.sql`, `V2__stock_reservations.sql`, test
`infrastructure/persistence/DatabaseMigrationTest`. Modify `pom.xml` and the `application*.yml` files. Delete
`schema-h2.sql`, test `schema.sql`, `docs/sql/`, `application-dev.yml`.

- [ ] Test, in a schema of its own with the application's Flyway settings: migrate to `1`, drop the history table, add
      10 in stock with a pending order of 3 and a paid order of 2, migrate, expect 3 reserved. Same with the column
      already there and 0. Watch it fail.
- [ ] `V1` is the old schema without `quantity_reserved`, with `TIMESTAMP(6) WITH TIME ZONE` as Hibernate made it.
      `V2` is the phase 2 script without its own transaction. `baseline-on-migrate: true`, `baseline-version: 1`.
      `ddl-auto: validate` on every profile. Fixtures use `CURRENT_TIMESTAMP - INTERVAL '5' MINUTE`.
- [ ] Full suite on H2, commit.

### Task 2: PostgreSQL on GitHub

**Files:** create `.github/workflows/ci.yml`. Modify `application-test.yml`.

- [ ] `spring.datasource.url: ${TEST_DB_URL:<the H2 address>}`; no fixed driver or dialect.
- [ ] Workflow on push and pull request: checkout with submodules, Java 21, `mvn -B verify` with
      `TEST_DB_URL=jdbc:tc:postgresql:16:///inventory?TC_DAEMON=true`. Push, read the result, fix what differs.

### Task 3: One address per route

**Files:** modify the controllers, `SecurityConfig`, `OpenApiConfig`, tests. Create test `web/ApiRoutesIntegrationTest`.

- [ ] MockMvc gets the `/api` context path for all tests, so they use the addresses clients use.
- [ ] Tests: `/api/api/orders` as admin is 404; `/api/admin/audit/products/{id}` is 200 for admin, 403 for customer,
      401 without a token; `/api/info` is public; the contract has no path starting with `/api` and has the server
      `http://localhost:8080/api`. Watch them fail, then remove the second prefix.
- [ ] Commit.

### Task 4: Coverage and contract checks

- [ ] Add the JaCoCo rule (`com/example/inventory/domain/**`, `LINE`, `0.95`) and watch `mvn verify` fail.
- [ ] Delete `Customer`, `OrderAggregate`, `OrderDomainService` and their test. Test the remaining rules of `Order`,
      `Product`, `CartItem`, `Money`, `SKU`, `OrderItem`, `Address`. Watch it pass.
- [ ] Order the exported contract by key, so it is the same on every machine. CI fails if `contracts/` has changes.

### Task 5: Documents and release

- [ ] Contract regenerated and pushed, pointer bumped. README, CHANGELOG, ADR, AGENTS.md, pitfalls, checklist, gap
      report, constitution commands. Independent review, fixes, pull request, CI green.
