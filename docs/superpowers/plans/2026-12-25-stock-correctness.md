# Stock Correctness Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Orders hold, deduct and release stock, and concurrent orders cannot oversell.

**Architecture:** `Product` owns the stock rules. Each order change runs in one retried transaction
(`RetryingTransaction`) that also changes the products. Domain events leave through a port and reach
WebSocket clients after commit.

**Tech Stack:** Spring Boot 3.5, Java 21, Spring Data JPA, Hibernate Envers, Spring Messaging, JUnit 5.

**Spec:** `docs/superpowers/specs/2026-12-25-stock-correctness-design.md` (approved)

**Execution:** in one session, task by task, then a review of the whole branch.

## Global Constraints

- One failing test, then the minimal code, then the next test (AGENTS.md section 2).
- `application` never depends on `infrastructure` or `web` (`ArchitectureTest`).
- No new dependencies. Both H2 schemas stay identical.
- `0 <= reserved <= in stock` after every change. Not enough stock is 409, an unknown product stays 400.
- Products are written in id order, and before the order.
- 1,000 expired orders are cancelled within 5 seconds.

## Review Focus

- A retry must re-read from the database. Spring clears the open-in-view session when a transaction rolls
  back, and a test where four buyers must all be served proves it (Task 7).
- Two lines for one product, including quantities whose sum overflows an `int` (Task 3).
- A database that already oversold has `reserved > in stock` after the counter is filled: reading
  products must still work, and available is 0 (Task 1).
- One order that cannot be released must not stop the timeout job (Task 4).
- A failing WebSocket push must not turn a committed payment into an error (Task 5).

---

### Task 1: Product stock rules and storage

**Files:** `domain/entities/Product.java`, `ProductJpaEntity`, `ProductJpaMapper`, `JpaProductRepository`,
both schemas, application and web `ProductResponse`, `ProductMapper`, `GetReservedInventoryQueryHandler`.
Tests: `domain/ProductStockTest`, `JpaPersistenceIntegrationTest`, `ReservedInventoryIntegrationTest`.

**Produces:** `int getQuantityReserved()`, `int available()`, and `Product reserve(long)`,
`release(long)`, `deductReserved(long)`, each returning a new `Product`.

- [ ] Unit tests: 10 in stock, reserve 3 gives 10/3/7; deduct gives 7/0/7; release gives 10/0/10; reserving
  11, releasing or deducting more than reserved throws `IllegalStateException`; zero or less throws
  `IllegalArgumentException`; reserved 5 of 3 has 0 available
- [ ] Column `quantity_reserved INTEGER NOT NULL DEFAULT 0` with `@ColumnDefault("0")`; nullable in `products_aud`
- [ ] `quantityAvailable` and `version` in product responses; the reserved report reads the counter
- [ ] Commit

### Task 2: Versions that are really checked

**Files:** `domain/entities/Order.java`, `OrderJpaMapper`, `JpaOrderRepository`, `JpaProductRepository`.
Test: `JpaPersistenceIntegrationTest`.

**Produces:** `Order.restore(id, customerId, items, address, status, createdAt, updatedAt, reservedUntil,
version)` and `Order.getVersion()`. A stale `save` throws `OptimisticLockingFailureException`.

- [ ] Tests: load the same order twice, save both, the second fails; the same for a product; a loaded order has no
  events and keeps its stored times
- [ ] Commit

### Task 3: Place, pay and cancel move stock

**Files:** create `application/RetryingTransaction.java`, `application/handlers/OrderStock.java`; modify the
place, pay, cancel, ship and deliver handlers.
Tests: `application/RetryingTransactionTest`, `OrderApplicationHandlersTest`, `web/OrderStockIntegrationTest`.

**Produces:** `<T> T RetryingTransaction.execute(Supplier<T>)`: 5 attempts on `ConcurrencyFailureException`, then
`IllegalStateException`.

- [ ] Tests: conflict then success returns the result; 5 conflicts give `IllegalStateException`; other errors are not retried
- [ ] Tests through REST: the design's figures for place, pay and cancel; repeated lines are summed; a failing second
  line reserves nothing; too many gives 409
- [ ] Commit

### Task 4: Timeout through the domain

**Files:** create `application/commands/ExpireReservationCommand.java` and its handler; modify `OrderRepository`
(`List<String> findExpiredPendingOrderIds(Instant)` replaces the bulk cancel), `ReservationTimeoutJob`.

- [ ] Tests: an expired order gives its stock back; an order that fails does not stop the next one; an order paid in the
  meantime is left alone; the benchmark passes
- [ ] Commit

### Task 5: Events after commit

**Files:** create `application/ports/DomainEventPublisher.java`,
`infrastructure/events/SpringDomainEventPublisher.java`,
`infrastructure/websocket/OrderEventWebSocketListener.java`; `ReservationExpiredEvent` gains `customerId`;
`OrderController` and the job stop pushing.

- [ ] Tests: each status is pushed once to its destination with an unchanged payload; nothing is pushed after a
  rollback; a failing push does not fail the payment
- [ ] Commit

### Task 6: Admin edits

**Files:** `UpdateProductCommandHandler`, application and web update requests, `ProductMapper`, `InventoryController`.

- [ ] Tests: an old `version` gives 409 and changes nothing; no `version` works; stock below reserved gives 409; an edit
  keeps the reserved quantity
- [ ] Commit

### Task 7: The gate

**Test:** `web/ConcurrentOrdersIntegrationTest`

- [ ] 20 buyers for 5 units: exactly 5 get 201, the others 409, stock is 5/5/0
- [ ] Pay and cancel at once: one 200, one 409, stock matches the winner
- [ ] Commit

### Task 8: Contract and documents

- [ ] `OpenApiContractExportTest`, `asyncapi-ws.md`, push the submodule, bump the pointer
- [ ] README (with the one-time SQL), CHANGELOG, release checklist, gap report, pitfalls, AGENTS.md, ADR
- [ ] `mvn clean test`, independent review, fixes, pull request
