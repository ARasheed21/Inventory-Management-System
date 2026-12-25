# Stock is reserved with a counter on the product

Status: Accepted, 2026-12-25

## Context

Orders compared their quantity with the stock and changed nothing, so several orders could take the same
units, and paid orders never reduced stock. The PRD asks for a 15 minute reservation that is released on
timeout, and for optimistic locking against overselling (stories 9, 13, 28).

## Decision

- **`Product` holds a reserved count** next to the stock, and owns the rules: placing reserves, paying
  deducts, cancelling and timing out release. Available is stock minus reserved.
- **The order and its products change in one transaction**, `RetryingTransaction`. An existing order is
  saved first, so the loser of a race for it stops before touching stock.
- **A product is locked while its stock changes**, in id order, so buyers of a popular product queue. With
  versions alone, one of ten simultaneous buyers was refused although there was enough for all.
- **Versions are still compared on every save**, which protects orders and outdated edits. On a conflict the whole transaction runs again, up to five times.
  After that the caller gets 409 and nothing has changed.
- **The timeout job expires orders in batches of 50.** One transaction per order took about 5 seconds for
  1,000 orders, which is the whole budget; batches take about 1. A batch that fails is repeated order by
  order, so a broken order cannot hold up the rest.
- **Domain events reach WebSocket clients after commit**, through the `DomainEventPublisher` port.

Subtracting from the stock when an order is placed was rejected: the shelf count would be lost, and an admin
edit would silently break it. A table of reservations was rejected as more than one warehouse needs.

## Consequences

- The counter repeats what the pending orders say, so every change to an order's status must go through a
  handler that moves stock. Changing the status in SQL leaves the counter wrong.
- Existing databases are upgraded by the migration `V2__stock_reservations.sql`.
- Every reservation, payment and release adds a revision to the product's audit history. The history endpoint has no
  paging yet, so it grows with sales.
- A push that fails after commit is lost. Clients re-fetch over REST, as the WebSocket contract says.
