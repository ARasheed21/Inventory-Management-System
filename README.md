# Inventory Management System

A Spring Boot 3 backend for an e-commerce inventory platform: product catalog, customer shopping cart, order lifecycle, and real-time order updates over WebSocket. Built as a modular monolith (domain / application / infrastructure / web layers) with JWT-based security and an OpenAPI-documented REST API.

## Features

- **Authentication** — `POST /auth/register` (self-service signup returning tokens), `POST /auth/login`, `POST /auth/refresh`, `POST /auth/logout`, `GET /auth/me` returning JWT access + refresh tokens (HS256 by default, RS256 optional). Tokens carry `userId`, `email`, and `ROLE_`-prefixed `roles`. Accounts are persisted in the database with BCrypt-hashed passwords. A refresh token works once, and logging out ends that login on the server; the access token still works until it expires (at most 15 minutes).
- **Security hardening** — password policy on registration (min 8 chars, letter + digit), per-username login rate limiting (returns `429 Too Many Requests` after repeated failures), and a startup guard that refuses to boot with the default `jwt.secret` outside the development profiles.
- **Product catalog** — paginated, searchable, category-filterable browsing (`GET /api/products`), the list of categories (`GET /api/products/categories`) and product details (`GET /api/products/{id}`). Admin-only create/update via `/api/inventory/products`, with every stock change captured in an Envers audit trail. Products show `quantityInStock` and `quantityAvailable` (not reserved). An update that sends the product's `version` is refused with `409` if the product changed since.
- **Product photos** — up to 5 per product, in display order; the first one is the cover. Every product response lists them under `images` with a small (480 px) and a large (1,200 px) address. Admins add (`POST /api/inventory/products/{id}/images`, form field `file`, JPEG or PNG up to 10 MB and 25 megapixels), order (`PUT .../images/order`) and delete them (`DELETE .../images/{imageId}`), for example in Swagger UI. The files (`GET /api/images/{imageId}/{size}`) need no login and can be cached for a year. Uploads are turned upright and lose hidden data such as the place. The server works on one picture at a time and needs up to 400 MB of memory for the largest ones, so give Java at least 768 MB (`-Xmx768m`).
- **Shopping cart** — CRUD under `/api/cart`, scoped to the authenticated customer. `POST /api/cart/checkout` orders the whole cart and empties it in one step, or changes nothing. Sending it again after a lost reply cannot order twice.
- **Orders** — place orders with a delivery address, pay, cancel, query status/history. Placing reserves the units, paying takes them out of stock, and cancelling or timing out gives them back. Ordering more than is available returns `409`, and concurrent orders cannot oversell. Customers can only see and act on their own orders; server derives ownership from the JWT. Responses show the address and the items as they were when the order was placed. `GET /api/orders` returns pages (`page`, `size`), newest first. `GET /api/orders/{id}/timeline` lists every status an order has had and when, for its owner and admins.
- **Payments** — `POST /api/orders/{id}/payment-session` starts a payment at [Paymob](https://paymob.com) (cards and mobile wallets, EGP) and returns the keys that open its checkout in the app. The order becomes PAID only when Paymob confirms it: with a signed message to `POST /api/payments/paymob/callback`, or, if that never arrives, when a job asks Paymob. Before a customer can start another payment for the same order, the server asks Paymob about the earlier ones, so that nobody pays twice. Forged, repeated, late or wrong-amount messages cannot make an order paid. While a payment is in progress, the units stay reserved for up to 3 more minutes. Without keys, development machines simulate payments. Money that arrives too late, twice or in the wrong amount is **refunded automatically**: a job requests the refund once, then asks Paymob until it is confirmed. A refund that does not work for a day is logged as an error, for an admin to make in Paymob's dashboard. Admins see the payments and refunds of an order with `GET /api/admin/orders/{id}/payments`.
- **Warehouse fulfillment** — `POST /api/orders/{id}/ship` and `POST /api/orders/{id}/deliver` (WAREHOUSE/ADMIN only) drive orders through PAID → SHIPPED → DELIVERED; invalid transitions return `409`. `GET /api/fulfillment/orders` returns pages of the PAID and SHIPPED orders, oldest first; DELIVERED orders need `status=DELIVERED`. `GET /api/fulfillment/orders/{id}` opens one of them; orders that were never paid return `404`.
- **Reservation UX** — every order response carries a server-computed `reservationSecondsRemaining`; expired reservations cancel automatically and push `RESERVATION_EXPIRED` to the owner's WebSocket queue. Paying past the reservation window fails with `409` and pushes `PAYMENT_FAILED`.
- **Audit history** — admin-only change history with who, when, and the values before and after: `GET /api/admin/audit/products/{id}` (in pages, newest first) and `GET /api/admin/audit/orders/{id}` (oldest first).
- **Reserved inventory report** — `GET /api/inventory/reserved` (WAREHOUSE/ADMIN) shows per-product stock, reserved-by-pending-orders, and available quantities.
- **Real-time updates** — STOMP over WebSocket at `/api/ws` with JWT authentication at CONNECT; user queue `/user/queue/orders`, per-order topics limited to the owner and staff, and one topic with every order for staff.
- **Push messages** — reach the customer while the app is closed: a reminder when 5 minutes are left to pay, and a message when the order is shipped or delivered. A phone registers with `PUT /api/devices/current` and gets messages until that login ends or it sends `DELETE /api/devices/current`. Messages are saved together with the order and sent by a job through Firebase Cloud Messaging, again and again while Google is unreachable. Without a key they are only logged.
- **Consistent error format** — every error (including security 401/403) returns `{timestamp, status, error, message, path}`.
- **OpenAPI/Swagger** — interactive docs generated from controller annotations.

## Technology stack

- Java 21
- Spring Boot 3.5.x (Web, Data JPA, Security, Validation, WebSocket, Actuator)
- Spring Security with OAuth2 Resource Server (JWT)
- PostgreSQL (default runtime) or H2 in-memory (local/test profiles)
- Springdoc OpenAPI / Swagger UI
- Maven, Docker Compose

## Prerequisites

- Java 21 or later (`java -version` must report 21)
- Maven 3.9+
- Docker Desktop (for the recommended PostgreSQL setup) — or none if you use the H2 local profile

> If you see `UnsupportedClassVersionError` or "class file version" errors, your JDK is too old — install JDK 21 and reopen your terminal.

## Run the application

### Option 1: PostgreSQL via Docker (recommended)

```bash
docker compose up -d          # postgres:16 on localhost:5432 (inventory_db / inventory / inventory)
mvn spring-boot:run "-Dspring-boot.run.profiles=dev"
```

### Option 2: In-memory H2 (no database installation needed)

```bash
mvn spring-boot:run "-Dspring-boot.run.profiles=dev,local"
```

Data does not persist across restarts with this profile.

### If the default port (8080) is already taken

Append a different port, e.g. 8081:

```bash
mvn spring-boot:run "-Dspring-boot.run.profiles=dev,local" "-Dspring-boot.run.arguments=--server.port=8081"
```

All examples below assume the server runs on **8081**; substitute your actual port where needed.

## Open the application

The API is served under the context path `/api`:

| URL | Description |
|---|---|
| http://localhost:8081/api/swagger-ui.html | Swagger UI |
| http://localhost:8081/api/v3/api-docs | OpenAPI JSON |
| http://localhost:8081/api/health | Health endpoint |
| ws://localhost:8081/api/ws | STOMP endpoint (SockJS) |

## Default credentials

Demo accounts for development. They are created at startup only under the `dev`, `local` or `test` profile (never together with `prod`), and only if the `accounts` table is empty. New customers can self-register via `POST /auth/register`.

| User | Password | Roles |
|---|---|---|
| `admin` | `admin` | `ROLE_ADMIN` |
| `warehouse` | `warehouse` | `ROLE_WAREHOUSE` |
| `customer` | `customer` | `ROLE_CUSTOMER` |

### First admin on a real server

Outside those profiles no demo accounts exist. Set `BOOTSTRAP_ADMIN_USERNAME`, `BOOTSTRAP_ADMIN_EMAIL` and `BOOTSTRAP_ADMIN_PASSWORD` for the first start. The admin is created only while no admin exists, and the password must meet the registration policy. Remove the settings afterwards.

> A database that was ever started with `dev` alone holds `admin/admin`, `warehouse/warehouse` and `customer/customer`. A real server refuses to start while one of them still has its demo password. Delete them (`DELETE FROM accounts WHERE username IN ('admin', 'warehouse', 'customer')`) and set a new `JWT_SECRET`, which also ends every session that was open with them.

### Database upgrades

The application creates and upgrades its tables itself when it starts, on every profile, with the Flyway migrations in `src/main/resources/db/migration`. A database from before Flyway is recognized and upgraded from there. Back it up first. If it was last used before 24 August 2026, start the previous version once with `dev`, so that all tables exist.

The upgrade to stock reservations adds a column and fills it once from the orders that are still pending. Stop every older version of the application before you start the new one. Orders paid before the upgrade never reduced `quantityInStock`, so check those numbers against the shelf.

Orders from before delivery addresses get the address `Unknown` with country `ZZ`. Everybody has to log in once after that upgrade.

## Manual API walkthrough

### 1. Register or login and get a token

```powershell
# Self-service registration (returns tokens immediately; password needs 8+ chars with a letter and a digit)
$newUser = Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/auth/register `
  -ContentType "application/json" -Body '{"username":"alice","email":"alice@example.com","password":"s3cret-pass"}'

# Or login with an existing account
$login = Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/auth/login `
  -ContentType "application/json" -Body '{"username":"customer","password":"customer"}'
$token = $login.accessToken

Invoke-RestMethod http://localhost:8081/api/auth/me -Headers @{Authorization="Bearer $token"}
# -> userId, username, email, roles = ["ROLE_CUSTOMER"]
```

Bad credentials return HTTP 401; duplicate username/email returns 409; weak passwords return 400.

A refresh token works once, so always store the new one. Logging out ends this login only:

```powershell
$login = Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/auth/refresh `
  -ContentType "application/json" -Body (@{refreshToken=$login.refreshToken} | ConvertTo-Json)
Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/auth/logout `
  -ContentType "application/json" -Body (@{refreshToken=$login.refreshToken} | ConvertTo-Json)
```

### 2. Create products (admin) and browse (anyone)

```powershell
$admin = (Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/auth/login `
  -ContentType "application/json" -Body '{"username":"admin","password":"admin"}').accessToken

$created = Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/inventory/products `
  -Headers @{Authorization="Bearer $admin"} -ContentType "application/json" -Body (@"
{"name":"Desk Lamp","description":"Compact lamp","price":"45.00","currency":"USD",
 "quantityInStock":25,"category":"lighting"}
"@)
$productId = $created.id        # <- use THIS id in the examples below

# Paginated catalog with search and category filter -> {content,total,page,size}
Invoke-RestMethod "http://localhost:8081/api/products?search=lamp&category=lighting&page=0&size=20" `
  -Headers @{Authorization="Bearer $token"}

# Product details
Invoke-RestMethod "http://localhost:8081/api/products/$productId" -Headers @{Authorization="Bearer $token"}

# Non-existent product -> 404 with the standard error body
Invoke-RestMethod "http://localhost:8081/api/products/does-not-exist" -Headers @{Authorization="Bearer $token"}
```

### 3. Shopping cart (as customer)

```powershell
$item = Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/cart `
  -Headers @{Authorization="Bearer $token"} -ContentType "application/json" `
  -Body ('{"productId":"' + $productId + '","quantity":2}')

Invoke-RestMethod http://localhost:8081/api/cart -Headers @{Authorization="Bearer $token"}

Invoke-RestMethod -Method Put -Uri "http://localhost:8081/api/cart/$($item.id)" `
  -Headers @{Authorization="Bearer $token"} -ContentType "application/json" -Body '{"quantity":5}'

Invoke-RestMethod -Method Delete -Uri "http://localhost:8081/api/cart/$($item.id)" `
  -Headers @{Authorization="Bearer $token"}

# Order everything in the cart -> 201 with the order, and an empty cart. 409 when the cart is empty
Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/cart/checkout `
  -Headers @{Authorization="Bearer $token"} -ContentType "application/json" `
  -Body '{"shippingAddress":{"street":"Tahrir Street 1","city":"Cairo","country":"EG","recipientName":"Mona Ali","phone":"+201001234567"}}'
```

### 4. Order lifecycle (as customer)

The server overrides `customerId` with the authenticated username — customers cannot create orders for others.

```powershell
$order = Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/orders `
  -Headers @{Authorization="Bearer $token"} -ContentType "application/json" -Body (@"
{"customerId":"customer","items":[{"productId":"$productId","quantity":5}],
 "shippingAddress":{"street":"Tahrir Street 1","city":"Cairo","country":"EG","recipientName":"Mona Ali","phone":"+201001234567"}}
"@)

Invoke-RestMethod "http://localhost:8081/api/orders/status/$($order.id)" -Headers @{Authorization="Bearer $token"}

Invoke-RestMethod -Method Post -Uri "http://localhost:8081/api/orders/$($order.id)/payment" `
  -Headers @{Authorization="Bearer $token"}

# Ownership check: another user gets 404 when reading someone else's order
$wh = (Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/auth/login `
  -ContentType "application/json" -Body '{"username":"warehouse","password":"warehouse"}').accessToken
Invoke-RestMethod "http://localhost:8081/api/orders/$($order.id)" -Headers @{Authorization="Bearer $wh"}   # -> 404
```

Admins may pass any `customerId` to `GET /api/orders` and use the notify endpoints:
`POST /api/orders/{id}/notify-user/{username}` (ADMIN-only) pushes a message to that user's `/user/queue/orders` STOMP queue.

`POST /orders/{id}/payment` works only while payments are simulated. With keys for Paymob it returns `409`, and the app pays through `payment-session` instead. That needs prices in `EGP`.

### 5. Warehouse fulfillment (as warehouse or admin)

After payment, warehouse staff move the order through the fulfillment pipeline:

```powershell
$wh = (Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/auth/login `
  -ContentType "application/json" -Body '{"username":"warehouse","password":"warehouse"}').accessToken

Invoke-RestMethod "http://localhost:8081/api/fulfillment/orders/$($order.id)" `
  -Headers @{Authorization="Bearer $wh"}     # -> what to pack and where it goes (404 if never paid)

Invoke-RestMethod -Method Post -Uri "http://localhost:8081/api/orders/$($order.id)/ship" `
  -Headers @{Authorization="Bearer $wh"}     # -> status SHIPPED (409 if not PAID)

Invoke-RestMethod -Method Post -Uri "http://localhost:8081/api/orders/$($order.id)/deliver" `
  -Headers @{Authorization="Bearer $wh"}     # -> status DELIVERED
```

Customers attempting these endpoints receive `403`. Each transition is pushed over WebSocket.

### 6. Audit history and reserved stock (admin/warehouse)

```powershell
# Full revision history of an order (ADD/MOD entries with author, timestamp, status snapshot) - admin only
$admin = (Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/auth/login `
  -ContentType "application/json" -Body '{"username":"admin","password":"admin"}').accessToken
Invoke-RestMethod "http://localhost:8081/api/admin/audit/orders/$($order.id)" -Headers @{Authorization="Bearer $admin"}

# Per-product reserved vs available stock - warehouse/admin
Invoke-RestMethod "http://localhost:8081/api/inventory/reserved" -Headers @{Authorization="Bearer $wh"}
```

### 7. Real-time updates (STOMP)

**When to use WebSocket instead of plain REST calls:**

| Scenario | Use |
|---|---|
| Customer's order page should flip to PAID/CANCELLED/SHIPPED/DELIVERED instantly, without refresh or polling | WebSocket (`/topic/orders/{orderId}`) |
| Staff should see new, paid and cancelled orders without refresh | WebSocket (`/topic/orders`) |
| Tell the customer that a reservation expired or a payment failed | WebSocket (`/user/queue/orders`) |
| One-off lookups ("what is this order's status?"), product browsing, checkout submit | REST — simpler, use `GET /api/orders/status/{orderId}` |

Rule of thumb: REST for request/response, WebSocket when the *server* needs to push something the client didn't ask for at that moment.

**Message format:** JSON `{ "orderId": "...", "status": "..." }` — payment, cancellation, shipping and delivery go to the order's topic and to the staff topic; reservation expiry (`RESERVATION_EXPIRED`) and payment failure (`PAYMENT_FAILED` with a `reason` field) go to the owner's queue. Messages are sent after the change is saved.
**Destinations:** `/user/queue/orders` (private, per user), `/topic/orders/{orderId}` (the order's owner and staff), `/topic/orders` (every order, staff only). Wildcards and client `SEND` frames are refused.
**Auth:** the STOMP `CONNECT` frame must carry `Authorization: Bearer <accessToken>`. Connections without a valid access token are closed.

#### Testing it manually (Node.js, single window)

> **Why not PowerShell?** .NET's `ClientWebSocket` fails the SockJS/Tomcat handshake on many setups
> (`The 'Connection' header value 'upgrade, keep-alive' is invalid`), and hand-rolled STOMP frames are easy to get wrong:
> every frame MUST end with a NUL character (`\0`) or the server silently ignores it. The script below handles both.
> Requires [Node.js](https://nodejs.org) 18+.

**One-time setup:**

```bash
mkdir ws-test && cd ws-test && npm init -y && npm install ws
```

Save as `ws-test.js`. The script is self-driving: it logs in as customer, creates an order,
subscribes to `/user/queue/orders`, then triggers the admin push itself and prints what arrives.

```javascript
// ws-test.js - set BASE to the port your server runs on (default 8080)
const WebSocket = require("ws");
const BASE = "http://localhost:8081";

function extractFrames(raw) {
  if (raw === "o" || raw === "h") return []; // SockJS open / heartbeat
  try { return [].concat(JSON.parse(raw)); }
  catch { // SockJS embeds raw control chars - extract frames tolerantly
    const out = [];
    for (const m of raw.matchAll(/"((?:[^"\\]|\\.)*)"/g)) { try { out.push(JSON.parse(`"${m[1]}"`)); } catch {} }
    return out;
  }
}

async function main() {
  // --- REST setup: login both users, create an order ---
  const post = async (path, body, token) => {
    const res = await fetch(BASE + path, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...(token ? { Authorization: `Bearer ${token}` } : {}) },
      body: body ? JSON.stringify(body) : undefined
    });
    const text = await res.text();
    if (!res.ok || !text.startsWith("{")) {
      console.error(`HTTP ${res.status} on ${path}. Got: ${text.slice(0, 120)}`);
      if (text.startsWith("<")) console.error("You are probably pointing BASE at the wrong port/server.");
      process.exit(1);
    }
    return JSON.parse(text);
  };

  const customer = await post("/api/auth/login", { username: "customer", password: "customer" });
  const admin = (await post("/api/auth/login", { username: "admin", password: "admin" })).accessToken;
  const prods = await (await fetch(`${BASE}/api/products`, { headers: { Authorization: `Bearer ${customer.accessToken}` } })).json();
  if (!prods.content.length) { console.error("No products in DB - create one via Swagger first"); process.exit(1); }
  const order = await post("/api/orders", { customerId: "x", items: [{ productId: prods.content[0].id, quantity: 1 }], shippingAddress: { street: "Tahrir Street 1", city: "Cairo", country: "EG", recipientName: "Mona Ali", phone: "+201001234567" } }, customer.accessToken);
  console.log("order created:", order.id);

  // --- WebSocket: connect, CONNECT, SUBSCRIBE ---
  const sess = Math.random().toString(36).slice(2, 10); // any unique session id
  const ws = new WebSocket(`ws://localhost:8081/api/ws/000/${sess}/websocket`);
  const send = f => ws.send(JSON.stringify([f + "\0"])); // JSON array + NUL terminator!
  let subscribed = false;

  ws.on("open", () => {
    console.log("sockjs open - sending STOMP CONNECT...");
    send(`CONNECT\naccept-version:1.2\nhost:localhost\nAuthorization:Bearer ${customer.accessToken}\n\n`);
  });

  ws.on("message", m => {
    for (const frame of extractFrames(m.toString())) {
      if (!subscribed && frame.startsWith("CONNECTED")) {
        subscribed = true;
        console.log("STOMP CONNECTED ok - subscribed to /user/queue/orders");
        console.log("listening... waiting for a push (script fires one itself in 500ms)");
        send("SUBSCRIBE\nid:sub-0\ndestination:/user/queue/orders\n\n");
        // fire the push as admin so there is something to receive:
        setTimeout(() =>
          fetch(`${BASE}/api/orders/${order.id}/notify-user/customer`,
            { method: "POST", headers: { Authorization: `Bearer ${admin}` } })
            .then(r => console.log("notify-user status:", r.status)), 500);
      } else if (frame.startsWith("MESSAGE")) {
        console.log("--- PUSH RECEIVED ---");
        console.log(frame);
        process.exit(0);
      }
    }
  });
  ws.on("error", e => { console.error("ws error:", e.message); process.exit(1); });
  setTimeout(() => { console.error("TIMEOUT - no push received after 15s"); process.exit(1); }, 15000);
}
main().catch(e => { console.error(e.message); process.exit(1); });
```

Run it:

```bash
node ws-test.js
```

Expected output:

```
order created: <orderId>
sockjs open - sending STOMP CONNECT...
STOMP CONNECTED ok - subscribed to /user/queue/orders
listening... waiting for a push (script fires one itself in 500ms)
notify-user status: 200
--- PUSH RECEIVED ---
MESSAGE
destination:/user/queue/orders
content-type:application/json
...

{"status":"USER_UPDATE","orderId":"<orderId>"}
```

Notes:
- If you skip the `Authorization` header in CONNECT, the server answers with an `ERROR` frame and closes the connection.
- In the Flutter/JS frontend you won't deal with any of this framing manually — libraries like `stomp_dart_client` (Dart) or `stompjs` + `sockjs-client` (web) handle SockJS wrapping and STOMP framing for you.
- The full flow is also covered by an automated test (`WebSocketIntegrationTest`).

## Run the tests

Full suite (647 tests, uses H2 automatically):

```bash
mvn test
```

The same tests on PostgreSQL 16, as GitHub Actions runs them for every push and pull request (needs Docker), in PowerShell:

```powershell
$env:TEST_DB_URL = "jdbc:tc:postgresql:16:///inventory?TC_DAEMON=true"; mvn clean verify; Remove-Item Env:TEST_DB_URL
```

`mvn clean verify` also fails when tests cover less than 95% of the domain layer.

Focused integration test:

```bash
mvn -Dtest=InventoryControllerIntegrationTest test
```

## Configuration

Key properties (see `src/main/resources/application.yml` and `.env.example`):

| Property | Default | Purpose |
|---|---|---|
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | `jdbc:postgresql://localhost:5432/inventory_db` / `inventory` / `inventory` | Database connection |
| `JWT_SECRET` | `change-me-please` | HS256 signing secret. **Startup fails with the default unless the `dev`, `local` or `test` profile is active (and `prod` is not)** |
| `BOOTSTRAP_ADMIN_USERNAME` / `BOOTSTRAP_ADMIN_EMAIL` / `BOOTSTRAP_ADMIN_PASSWORD` | empty | First admin account, created outside the development profiles while no admin exists |
| `jwt.use-rs256` | `false` | Switch to RS256 with PEM keys (`docs/frontend-req/rs256.md`) |
| `FCM_SERVICE_ACCOUNT` | empty | Path of the key file of a Google service account that may only send messages (role `roles/firebasecloudmessaging.admin`). Keep the file out of the repository. Empty: push messages are only logged. A file that cannot be used stops the start |
| `PAYMOB_SECRET_KEY` / `PAYMOB_PUBLIC_KEY` / `PAYMOB_API_KEY` / `PAYMOB_HMAC_SECRET` | empty | Keys from Paymob's dashboard. **Startup fails without them unless the `dev`, `local` or `test` profile is active (and `prod` is not)**, and always when only some of the Paymob settings are there |
| `PAYMOB_CARD_INTEGRATION_ID` / `PAYMOB_WALLET_INTEGRATION_ID` | empty | The payment methods, in EGP. Without the wallet id, customers can pay by card only. Test ids go with test keys |
| `PAYMOB_CALLBACK_URL` | empty | `https://<server>/api/payments/paymob/callback`. On a PC, Paymob cannot reach it: use `https://localhost/api/payments/paymob/callback`, and the job confirms payments after a minute or so |
| `PAYMOB_BASE_URL` | `https://accept.paymob.com` | Paymob's address for Egypt |
| `cors.allowed-origins` | comma-separated list | Allowed browser origins |
| `jwt.access-token-expiration-seconds` / `jwt.refresh-token-expiration-seconds` | `900` / `604800` | Token lifetimes |
| `spring.servlet.multipart.max-file-size` | `10MB` | Largest product photo. The database keeps the smaller copies, not the upload |
| `security.login.max-attempts` / `security.login.window-seconds` | `5` / `60` | Login lockout threshold and window (per username) |

## Project structure

- `src/main/java/com/example/inventory/domain` — domain entities, value objects, repository interfaces
- `src/main/java/com/example/inventory/application` — commands, queries, handlers (use cases), ports (e.g., `PaymentFailureNotifier`)
- `src/main/java/com/example/inventory/infrastructure` — JPA persistence with Envers auditing, security (JWT, rate limiting, secret guard), WebSocket, push messages, scheduled jobs
- `src/main/java/com/example/inventory/web` — REST controllers, DTOs, exception handling
- `src/test/java` — unit and integration tests (647 tests)
- `contracts/` — **git submodule** shared with the frontend repo: `api/openapi.yaml` (OpenAPI 3 contract — regenerate via `mvn test -Dtest=OpenApiContractExportTest` after any API change, then commit inside the submodule and bump the pointer), `ws/asyncapi-ws.md` (WebSocket/STOMP destinations, auth, push payloads), `push/notifications.md` (push messages on phones), `prd/frontend-prd.md` (frontend product requirements)
- `docs/prd-compliance-gap-report.md` — PRD compliance status; all identified gaps are resolved
- `AGENTS.md` — binding rules for AI agents/humans implementing features here (workflow, architecture, contract-first, testing conventions)
- `docs/development-pitfalls.md` — build/testing gotchas and project conventions; read before extending the codebase
- `docs/frontend-req/` — frontend requirements contract and preparation plan

## Notes

- To change the database, add a new file `V<next number>__<what>.sql` to `src/main/resources/db/migration`. Never edit one that was released. Hibernate only checks that tables and entities match.
- Error responses always follow the same JSON shape so clients can centralize handling.
- For production: set a strong `JWT_SECRET` (the app refuses to start without one outside the development profiles), restrict `cors.allowed-origins`, and use PostgreSQL rather than H2.
- Login attempts are rate-limited per username: after 5 failures within 60s (configurable), even correct passwords return `429` until the window expires.
- Product and order changes are audited via Hibernate Envers (`revinfo`, `*_aud` tables); expose history through `/api/admin/audit/*`. Each revision names the signed-in user, or `system` for scheduled jobs.
