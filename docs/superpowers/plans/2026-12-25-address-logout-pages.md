# Delivery address, logout and order pages Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Orders carry a delivery address and show their items, lists are paged by the database, logout works on the server.

**Architecture:** `Order` and `OrderItem` carry the new facts and `OrderResponse.of(Order)` is the only mapping. The
order repository searches with filters and pages. `LoginSessions` in `infrastructure/security` owns refresh tokens.

**Tech Stack:** Spring Boot 3.5, JPA, Flyway, Spring Security JWT.

**Spec:** `docs/superpowers/specs/2026-12-25-address-logout-pages-design.md`

## Global Constraints

- Required: `street`, `city`, `country` (`[A-Z]{2}`). Optional: `state`, `postalCode`. At most 255 characters each.
- `page` from 0, `size` 1 to 100, default 20. Values outside are moved to the nearest limit, as for products.
- Grace period after a refresh: 30 seconds. Sessions last 7 days from the last refresh.
- SQL runs on H2 and PostgreSQL. Orders from before get `Unknown`, and country `ZZ`.
- New columns on `orders` and `order_items` go into the `_aud` tables too.

## Review Focus

1. Two refreshes at the same moment: both get working tokens (Task 3).
2. Logout with an already rotated, expired or invented token: 204, and nothing else is logged out (Task 3).
3. A full page of orders does not cause a query per order (Task 2).
4. An address longer than a column: 400, not 500 (Task 1).
5. Delivered orders do not push open work off the first page of the fulfillment queue (Task 2).

### Task 1: Address and items

**Files:** `Address`, `OrderItem`, `Order`, `OrderResponse`, `CreateOrderRequest` (application and web), `OrderMapper`,
`OrderJpaEntity`, `OrderItemJpaEntity`, `OrderJpaMapper`, all order handlers, `V3__order_details.sql`. Test:
`web/OrderDetailsIntegrationTest`.

- [x] Tests: the address and items come back from create, get, list and queue; a later product rename does not change the
      order; each missing or invalid field is 400; another customer gets 404, the warehouse sees them in the queue.
- [x] `OrderItem(productId, productName, quantity, unitPrice, sku)`; no default address in production code.

### Task 2: Pages

**Files:** `OrderRepository.search`, `JpaOrderRepository`, `ListOrdersQueryHandler`, `GetFulfillmentQueueQueryHandler`,
`OrderPage`, web `OrderListResponse`, `OrderController`. Test: `web/OrderPagesIntegrationTest`.

- [x] Tests: newest first, oldest first in the queue, page and total, limits, filters, own orders only, unknown status 400,
      number of queries does not grow with the page.
- [x] Without a status the queue holds open work: `PAID` and `SHIPPED`. `DELIVERED` needs the filter.
- [x] Remove `findAll` and `findByCustomerId` from `OrderRepository`.

### Task 3: Login sessions

**Files:** `LoginSessionJpaEntity` and repository, `LoginSessions`, `JwtService`, `AuthController`,
`V5__login_sessions.sql`. Test: `web/LoginSessionIntegrationTest`.

- [x] `AuthResponse start(RegisteredUser)`, `Optional<AuthResponse> refresh(String refreshToken)`, `void end(String refreshToken)`.
- [x] Tests: the list in the spec, and an account deletion ends its sessions.

### Task 4: Contract, documents, review, pull request
