# Stock correctness (phase 2) design

Status: approved 2026-12-25

## Why

Placing, paying, cancelling or timing out an order never changes stock, so the shop can sell more
than it has (PRD stories 9, 13, 28). The gate for this phase is: **concurrent orders cannot oversell**.

## How it works today

- `PlaceOrderCommandHandler` compares each order line with `quantityInStock`. It ignores what other
  orders hold, and two lines for the same product are checked separately.
- Payment does not reduce stock. After payment the "reserved" figure drops and the units look free again.
- Handlers have no transaction of their own, so an order and its stock could not change together.
- `Order` carries no version. `JpaProductRepository.save` sets a version on an entity it has just
  reloaded, which Hibernate ignores. Neither detects a stale write.
- `ReservationTimeoutJob` writes `CANCELLED` straight to the table, bypassing `Order.expireReservation`.
- Domain events are recorded and never published. Loading an order replays them.

## Approaches

| | How | Trade-off |
|---|---|---|
| **A. Reserved counter on the product (recommended)** | New `quantity_reserved` column; available = in stock - reserved | Fast reads, and the rules live in `Product`. Needs a new column |
| B. Subtract from `quantityInStock` when ordering | Add it back on cancel | No new column, but the system no longer knows the real shelf count, and an admin edit silently breaks it |
| C. Separate `stock_reservations` table | One row per order line | Best history, but more code and joins than one warehouse needs now |

## Rules

| Event | In stock | Reserved |
|---|---|---|
| Order placed | same | + quantity |
| Order paid | - quantity | - quantity |
| Order cancelled or timed out | same | - quantity |
| Shipped, delivered | same | same |

Example with 10 in stock and an order for 3: placed gives 10 in stock, 3 reserved, 7 available;
paid gives 7, 0, 7; cancelled instead gives 10, 0, 10.

Always true: `0 <= reserved <= in stock`. An order takes all of its lines or none.

## Design

1. **Domain.** `Product` gains `quantityReserved`, `available()`, `reserve(n)`, `release(n)` and
   `deductReserved(n)`. Lines for the same product are added up first.
2. **One transaction.** Placing, paying, cancelling and expiring each change the order and its products
   in one transaction. Products are handled in id order to avoid deadlocks.
3. **Versions.** `Order` and `Product` carry the version they were read with, and saving compares it.
   This covers two buyers for the last unit, and payment racing cancellation or timeout.
4. **Retry.** A version conflict while changing an order is retried a few times in a new transaction,
   re-reading everything. If it still conflicts, the answer is 409 and nothing has changed. (Added after
   review: products are also locked while their stock changes, so buyers queue instead of colliding.)
5. **Timeout job.** Finds expired orders and expires them through the domain in batches of 50. A batch that
   fails is repeated one order at a time, so one bad order cannot block the rest. (Changed while building:
   one transaction per order used up the whole benchmark time.) The 1,000 orders in 5 seconds benchmark must still pass.
6. **Events.** A port publishes domain events and an adapter sends WebSocket messages only after the
   transaction commits. New messages on `/topic/orders/{id}`: `PAID` and `CANCELLED`.
   `RESERVATION_EXPIRED`, `SHIPPED` and `DELIVERED` keep their payloads and destinations. Loading an
   order no longer produces events.

## API changes

- Product responses gain `quantityAvailable` and `version`. `quantityInStock` keeps its meaning.
- Product update accepts an optional `version`. If it is out of date the answer is 409, so an admin's old
  form cannot undo sales made meanwhile. Without it, the update works as today.
- Lowering `quantityInStock` below the reserved quantity gives 409.
- **Breaking:** ordering more than is available gives 409 instead of 400, because the request is valid and
  the stock is what conflicts.
- `/inventory/reserved` keeps its shape and reads the new counter.
- OpenAPI and the WebSocket contract are updated and pushed with the work.

## Existing databases

The `dev` profile adds the column itself, with default 0. Other databases need it added by hand until
migrations arrive in phase 3. In both cases the counter must be filled once from orders still pending:
`docs/sql/2026-12-25-stock-reservations.sql` does both.

## Tests

- Unit: each `Product` rule and its limits; repeated lines for one product.
- Integration: place, pay, cancel and expire each give the figures above; a failing line reserves nothing;
  stale admin edit; stock below reserved; each push is sent after commit and not after a rollback.
- Concurrency: many buyers for fewer units, exactly the available number succeed; payment against
  cancellation has one winner and correct stock.
- These run on H2. Repeating them on PostgreSQL belongs to phase 3 (Testcontainers).

## Not included

Cancelling paid orders and refunds, a stock adjustment endpoint, low-stock alerts, cart stock checks, the
`GET /inventory` stub, migrations and CI.
