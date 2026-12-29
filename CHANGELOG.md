# Changelog

All notable changes to this project will be documented in this file.

## [0.1.0] - 2026-08-24

### Added
- Self-service customer registration (`POST /auth/register`) backed by database-persisted accounts with BCrypt password hashes; duplicate signup returns 409.
- Warehouse fulfillment endpoints (`POST /api/orders/{id}/ship`, `/deliver`) restricted to WAREHOUSE/ADMIN roles, with invalid lifecycle transitions returning 409.
- Server-computed reservation countdown (`reservationSecondsRemaining`) on every order response and on the order-status endpoint.
- WebSocket push notifications: `RESERVATION_EXPIRED` when the timeout job cancels orders, and `PAYMENT_FAILED` (with reason) via a `PaymentFailureNotifier` application port when payment cannot proceed.
- Payment guard: paying an order past its reservation window fails with 409 instead of silently succeeding.
- Admin audit-history endpoints (`GET /api/admin/audit/products/{id}`, `/orders/{id}`) exposing Envers revisions with author, timestamp, revision type, and field snapshots.
- Product auditing via Envers (`@Audited` on `ProductJpaEntity`, `products_aud` table).
- Reserved-inventory report (`GET /api/inventory/reserved`) aggregating pending-order allocations per product for warehouse/admin users.
- Security hardening: startup guard refusing default `jwt.secret` under production profiles, password policy on registration, per-username login rate limiting (`429` after threshold failures).

### Changed
- User registry migrated from in-memory catalog to database-backed accounts seeded at startup (admin/warehouse/customer).
- Global exception handler now maps `AccessDeniedException` to 403, `AuthenticationException` to 401, and `IllegalStateException` to 409.
- Missing-entity handlers (payment, ship, deliver) return 404 via `ResourceNotFoundException`.
- Order repository bulk cancellation returns cancelled orders so the timeout job can notify owners.

### Verified
- Full suite green: 72 tests (unit, integration, STOMP WebSocket, security).
- All ten PRD compliance gaps closed; see `docs/prd-compliance-gap-report.md`.

## [Unreleased]

### Security
- Paying for or cancelling another customer's order no longer changes it. Ownership is checked in the handlers, before any change or notification.
- Refresh tokens are refused as access tokens, on REST and WebSocket.
- WebSocket connections need an access token. Order topics are limited to the owner and staff, and wildcards and client `SEND` frames are refused.
- Demo accounts and the default `jwt.secret` work only under the `dev`, `local` or `test` profile, and never together with `prod`.
- A real server refuses to start while a demo account still has its well-known password.
- A refresh token stops working when its account is deleted, even if the username is registered again.
- Audit history records the signed-in user instead of always `system`. Nobody can register as `system`.
- The first admin on a real server is created from `BOOTSTRAP_ADMIN_USERNAME`, `BOOTSTRAP_ADMIN_EMAIL` and `BOOTSTRAP_ADMIN_PASSWORD`.

### Payments
- `POST /orders/{id}/payment-session` starts a payment at Paymob, with cards and mobile wallets in EGP. An order becomes paid only when Paymob confirms it, with a signed message or when a job asks.
- `POST /orders/{id}/payment` is for development only. A server with keys for Paymob refuses it with 409.
- A payment in progress keeps the units reserved for up to 3 more minutes.
- Money that arrives for a cancelled order, twice, or in the wrong amount does not pay the order. It is refunded automatically.
- A refund is requested once and then looked up at Paymob until it is confirmed. It is requested again only after a clear refusal. What does not work for a day is logged as an error and becomes `STUCK`: refund it in Paymob's dashboard, and the server notices it within a day. The database is upgraded at startup (`V9`), and refunds that were due before are made then.
- `GET /admin/orders/{id}/payments` shows admins every payment of an order, with its refunds.
- **Breaking:** new orders need `recipientName` and `phone` in the `shippingAddress`. The contract describes it as `ShippingAddressRequest`. Responses keep `ShippingAddress`, where both are missing for older orders. The database is upgraded at startup (`V8`).
- A request no longer keeps a database connection between its queries (`open-in-view` is off).

### Stock
- Orders now move stock: placing reserves units, paying takes them out of stock, cancelling or timing out gives them back. Concurrent orders cannot oversell.
- An order, its stock and its messages succeed or fail together. A change that collides with another one is repeated, and ends in 409 if it keeps colliding.
- Product responses have `quantityAvailable` and `version`. Sending `version` in an update refuses the edit when the product changed since, and stock cannot drop below the reserved units.
- `PAID` and `CANCELLED` are pushed to `/topic/orders/{id}`. All order messages are sent after the change is saved.
- Existing databases are upgraded at startup (see Build and database).

### Catalog
- Product pages sort by name and then by id. Products with the same name were repeated or skipped between pages before.

- Products have up to 5 photos. Every product response lists them under `images`, and `GET /images/{imageId}/{size}` serves the files without a login. Admins add, order and delete photos under `/inventory/products/{id}/images`.
- Photos are stored in PostgreSQL in two sizes. The database is upgraded at startup (`V6`).

### Errors
- A request body that cannot be read returns 400, and an unsupported content type 415, on every endpoint. An unsupported method returns 405. All were 500 before.

### Cart
- `POST /cart/checkout` orders everything in the cart and empties it, or changes nothing. Two checkouts at once, or a second one after a lost reply, make one order.
- Orders keep the currency of their products. Every order was stored and shown in USD before, whatever its products cost.
- Changing or removing a cart item that is gone returns 404, as the contract said. It was 400 before.
- An order cannot mix currencies (400). Its total added them up as if they were the same before.

### Push messages
- Customers get a push message when 5 minutes are left to pay, and when an order is shipped or delivered. Phones register with `PUT /devices/current` and stop with `DELETE /devices/current` or a logout.
- Messages go through Firebase Cloud Messaging with the key in `FCM_SERVICE_ACCOUNT`, and are only logged without one.
- Access tokens name their login in the claim `sid`. A token from before the update gets 401 on `/devices/current`; refreshing it helps. The database is upgraded at startup (`V7`).

### Orders and login
- `GET /orders/{id}/timeline` tells the owner of an order, and admins, every status it has had and when. It does not say who made the change.
- `GET /fulfillment/orders/{id}` opens one paid, shipped or delivered order of any customer, for warehouse workers and admins. Before, a worker could only find it in the list.
- Orders carry a delivery address and show their items, with the product name and price of the moment they were placed.
- `POST /auth/logout` ends a login on the server. A refresh token works once, and using an old one again ends that login. The previous token is accepted for 30 more seconds, so a lost answer does not log anyone out.
- Order lists are filtered, sorted and paged by the database.
- An error while refreshing that has nothing to do with the token returns 500 instead of 401.
- Register, login, refresh and logout ignore the `Authorization` header, so an expired access token no longer blocks them.

### Live updates
- Every payment, cancellation, shipping and delivery is also sent to `/topic/orders`, for warehouse workers and admins. Nothing was sent there before.
- The server sends WebSocket heartbeats to clients that ask for them, so they notice a lost connection. It asks for none itself.
- New orders (`PENDING`), and orders that were not paid in time (`CANCELLED`), are also sent to `/topic/orders`, so a list of all orders stays current. Customers get the same messages as before.

### Audit history
- `GET /admin/audit/products/{id}` returns pages, newest first (see Breaking). Every sale adds entries, so the whole list kept growing.
- Entries have `previous`, the values before the change, for products and orders. The product history also shows the description.

### Build and database
- Flyway creates and upgrades the database at startup, on every profile. It takes over databases that Hibernate made and replaces the manual stock script. The `dev` profile no longer lets Hibernate change tables.
- GitHub Actions runs all tests on PostgreSQL 16 for every push and pull request, and fails when the committed API contract is out of date.
- `mvn verify` fails when tests cover less than 95% of the domain layer.
- **Breaking:** addresses that start with `/api/api/` are gone. The audit history is at `/api/admin/audit/...` and the info endpoint at `/api/info`.
- The API contract lists every route once, relative to the server address `http://localhost:8080/api`.
- Removed the unused `Customer`, `CustomerJpaEntity`, `OrderAggregate` and `OrderDomainService`. An existing empty `customers` table is left alone.

### API contract
- Every answer names its media type, JSON almost everywhere, instead of `*/*`. Generated clients read `*/*` as files.
- Answers say which fields always have a value. A client that is generated again gets fields that can no longer be missing.
- `POST /orders/{id}/ship` and `/deliver` name their 404 and 409 answers.
- Every 4xx answer is described as `ApiError`, and `GET /auth/me` as `UserProfileResponse`. The data itself is unchanged, except that the 429 of the login now has the `timestamp` that every other error has.

### Breaking for clients
- Starting without a development profile needs the `PAYMOB_*` settings.
- `GET /admin/audit/products/{id}` returns `{content, total, page, size}` with the newest change first, 20 by default, instead of a list with the oldest first.
- `POST /orders` needs `shippingAddress` with `street`, `city` and a two-letter `country`.
- `GET /orders` and `GET /fulfillment/orders` return `{content, total, page, size}` instead of a list, 20 orders by default. An unknown `status` is 400.
- `GET /fulfillment/orders` leaves out DELIVERED orders unless `status=DELIVERED` is sent.
- Refresh tokens work once: store the new one after every refresh. Tokens from before are refused, so everybody logs in again once.
- Ordering more than is available returns 409 instead of 400.
- `GET /orders/{id}`, `GET /orders/status/{id}` and `POST /orders/{id}/cancel` return 404 instead of 400 for an order that does not exist.
- `/topic/orders/{id}` was open to anyone. It now needs the owner's or a staff member's access token.
- Starting without a profile needs `JWT_SECRET` and creates no demo accounts.

### Added
- `GET /products/categories` lists every category in use once, for the category filter of the customer app.
- Completed the web API and OpenAPI transport boundary for order management.
- Added controller integration coverage for API contracts and security posture.
- Added a deterministic end-to-end order lifecycle regression test.
- Added a performance benchmark proof for pending-order timeout cancellation.

### Changed
- Aligned the release documentation package with the verified implementation baseline.
- Added release governance artifacts and ADR structure for final publication readiness.

### Verified
- Maven verification passes with the repository-wide test suite green.
- Benchmark proof validates that the timeout path processes pending reservations within the required threshold.
