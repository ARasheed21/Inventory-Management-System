# Delivery address, logout and order pages (phase 4, part 1) design

Status: approved on 2026-12-25

## Why

The customer app cannot be finished against today's API. These are the gaps that change the contract, so they come
before the app is updated:

- Every order ships to "Default Street". The customer cannot give an address and the warehouse cannot see one.
- Logging out only forgets the tokens on the phone. A stolen refresh token keeps working for 7 days, and every refresh
  makes a new one while the old one stays valid.
- Order lists load all orders of all customers into memory and return them all at once.
- An order response does not say what was ordered, although the frontend requirements need it (stories 31, 44 and 47).

## Goals and limits

- Goals: a real address on every order, a logout that the server enforces, order lists that stay fast, orders that show
  their items.
- Not included: saved address books, delivery costs, address checks, logging out all devices, password reset, email
  verification, the Flutter app itself, deployment.

## Approaches

**Address**

| | How | Trade-off |
|---|---|---|
| **A. On each order (recommended)** | The order request carries the address, and the order keeps it | Simple, and an old order never changes. The app fills it in from the last order |
| B. On the account | One saved address, copied to each order | Nice for repeat buyers, but needs profile endpoints and still needs a different address per order |

**Logout**

| | How | Trade-off |
|---|---|---|
| **A. Login sessions in the database (recommended)** | Each login is a row, and refreshing checks it | Logout and stolen tokens are handled. An access token already handed out works until it expires, at most 15 minutes |
| B. Check the session on every request | As A, for access tokens too | Logout is immediate, but every request costs a database query |
| C. List of blocked tokens | Remember logged-out tokens | Less to store, but does not notice a stolen refresh token |

## Design

### 1. Address and items on orders

- `POST /orders` needs `shippingAddress`: `street`, `city` and `country` (two-letter code) are required, `state` and
  `postalCode` are optional. A missing or invalid address is 400.
- Order responses contain `shippingAddress` and `items` (`productId`, `productName`, `sku`, `quantity`, `unitPrice`).
  The owner, admins and the warehouse see them.
- The address and the product names are copied into the order when it is placed and do not change afterwards.
- Migration `V3` adds the columns, `V4` the indexes for the lists. Orders from before get "Unknown".

### 2. Logout and login sessions

- Logging in or registering starts a session. The refresh token names the session and its own id.
- `POST /auth/refresh` returns a new pair, and the old refresh token stops working.
- If an old refresh token is used again, someone may have copied it, so the whole session ends and that device must log
  in again. For 30 seconds after a refresh the previous token is still accepted, so a lost answer or two refreshes at
  once on a bad connection do not log the customer out.
- `POST /auth/logout` with the refresh token ends the session. It always answers 204, also for an unknown token.
- Other devices stay logged in. A session ends by itself after 7 days without a refresh, as today.
- Migration `V5` adds the table. Everybody has to log in once after the upgrade.

### 3. Pages

- `GET /orders` and `GET /fulfillment/orders` take `page` (from 0) and `size` (1 to 100, default 20), and return
  `content`, `total`, `page` and `size`, like products.
- `/orders` shows the newest first. The fulfillment queue shows the oldest first, so nothing waits
  forever. Delivered orders are left out unless `status=DELIVERED` is sent; otherwise they would fill the first pages.
- The database does the filtering, sorting and paging, with indexes for both lists. An unknown `status` is 400 instead
  of an empty list.

## API changes

- **Breaking:** `shippingAddress` is required to place an order.
- **Breaking:** both order lists return a page object instead of a plain list.
- **Breaking:** refresh tokens work once, and those from before the upgrade are refused.
- New: `POST /auth/logout`, and `items` and `shippingAddress` in order responses.

## Tests

- Address: stored and returned as sent, each missing field refused, not visible to another customer, visible to staff.
- Sessions: refresh rotates, logout stops refreshing, reuse after 30 seconds ends the session, reuse within 30 seconds
  does not, two refreshes at once both work, other devices are not affected.
- Pages: order, limits, totals and filters, only the customer's own orders, and a fixed number of database queries per
  page.
- Everything runs on H2 and PostgreSQL.

## Known limits

- The fulfillment queue skips finished orders in the index. With a million orders that takes about 0.1 seconds, and an
  index for PostgreSQL only would then be the next step.
- After logout an access token works until it expires, at most 15 minutes. An open WebSocket stays open until the app
  closes it.
