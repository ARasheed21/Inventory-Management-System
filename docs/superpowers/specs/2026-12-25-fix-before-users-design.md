# Fix before any users: design

Status: approved by Ahmed on 2026-12-25. Date: 2026-12-25.

## Intent

Close the security gaps that make it unsafe to let a real person use the system. This is phase 1 of
the 21 Dec 2026 status report. Done means the cross-user and token-misuse tests pass, along with the
full suite.

Not in this phase: stock correctness (phase 2); migrations, CI, Testcontainers and the duplicate
routes (phase 3).

## What the code does today

All five findings from the report were confirmed by reading the current code. The baseline is
80 tests, all passing.

| # | Finding | Where |
|---|---|---|
| 1 | Pay and cancel save the change, then check who owns the order. A stranger gets a 404, but the order is already paid or cancelled. | `OrderController.processPayment`, `cancelOrder` |
| 2 | A refresh token (7 days) is accepted wherever an access token (15 minutes) is. Nothing checks the `type` claim. | `SecurityConfig.jwtDecoder`, `StompJwtChannelInterceptor` |
| 3 | A STOMP CONNECT without a token is accepted as an anonymous session. | `StompJwtChannelInterceptor` |
| 4 | `admin/admin`, `warehouse/warehouse` and `customer/customer` are created in every environment, production included. | `UserRegistry.seedAccounts` |
| 5 | The audit author is the constant `"system"`. | `AuditRevisionListener` |

Reading around them turned up six related gaps:

- **A.** Authenticating the connection is not enough. Any customer could still subscribe to another
  customer's `/topic/orders/{id}`, or to all of them with a wildcard. A client can also SEND straight
  to a broker destination and fake an order update.
- **B.** The interceptor checks only the `CONNECT` command. STOMP 1.2 also allows a `STOMP` command
  that does the same thing, and it would skip the check.
- **C.** With seeding limited to dev, nothing can create the first admin in production, because
  registration only creates customers.
- **D.** `JwtSecretGuard` rejects the well-known default secret only under `prod`/`production`. An app
  started with no profile accepts it, so anyone can sign their own admin token.
- **E.** Reading or cancelling an order that does not exist returns 400, while someone else's order
  returns 404. The difference reveals which order ids exist.
- **F.** A user could register the name `system` and look like a background job in the audit trail.

## Approaches

**Ownership**
1. *Pass the caller into the command and check in the handler before any change (chosen).* Every entry
   point is protected, and it is unit-testable without Spring.
2. Load the order in the controller first, then call the handler. Smaller, but the next caller of the
   handler can forget the check, which is how this bug happened.
3. `@PreAuthorize` with an ownership bean. This puts the rule in annotations, outside the application
   layer.

**Token type**
1. *Make the default `JwtDecoder` accept access tokens only, with a separate decoder for
   `/auth/refresh` (chosen).* REST and STOMP are both covered, and new code is safe by default.
2. Check in `JwtAuthenticationConverter`. Fewer lines, but any code that uses the decoder directly
   would skip it.

**WebSocket rules**
1. *Extend the existing channel interceptor (chosen).* No new dependency.
2. Spring Security's `@EnableWebSocketSecurity`. It needs a new dependency and enforces a CSRF token
   that the current clients do not send.

## Design

1. **Ownership.** A small `Requester(username, admin)` record in `application` is added to the pay,
   cancel and get-order commands and queries. Handlers throw `ResourceNotFoundException` for a missing
   order and for someone else's order alike, before any change and before any notification. Admins may
   act on any order, as today. The controller's `assertOwnership` is removed.
2. **Tokens.** The default decoder requires `type=access` as well as the normal expiry checks. A token
   with no type is rejected.
3. **WebSocket.**
   - Connecting requires a valid access token, for both `CONNECT` and `STOMP`. Otherwise the client
     gets an ERROR frame and the connection closes.
   - Subscribing is limited to `/user/queue/orders`, and to `/topic/orders/{id}` for the owner and
     for warehouse and admin staff. Wildcards are refused. Staff may also use `/topic/orders`.
   - Client SEND is refused, since the application has no inbound message handlers.
4. **Accounts.** Seeding moves to its own class, active only under `dev`, `local` or `test`, and never
   together with `prod`. The unused `spring.security.user` admin/admin block is removed.
   Outside those profiles, the first admin is created from `BOOTSTRAP_ADMIN_USERNAME`,
   `BOOTSTRAP_ADMIN_EMAIL` and `BOOTSTRAP_ADMIN_PASSWORD`, only if no admin exists, and only if the
   password meets the registration policy.
5. **Secret guard.** The default `jwt.secret` is allowed only under `dev`, `local` or `test`. Any other
   start fails with the existing message.
6. **Audit author.** The listener records the logged-in username. It records `system` when there is no
   user, as in scheduled jobs. Registration refuses the name `system`.

## What changes for clients

- `GET /orders/{id}`, `GET /orders/status/{id}` and `POST /orders/{id}/cancel` return 404 instead of
  400 when the order does not exist.
- WebSocket clients must send an access token and may subscribe only to the destinations above.
- Starting without a profile now needs `JWT_SECRET` and creates no demo accounts.
- `contracts/api/openapi.yaml` is regenerated and `contracts/ws/asyncapi-ws.md` is updated.

## Tests, written first, in this order

1. A stranger's pay leaves the order PENDING and returns 404, and the owner gets no notification.
2. A stranger's cancel leaves the order PENDING and returns 404. An admin can still do both.
3. Missing and foreign orders give the same 404.
4. A refresh token is refused on a REST endpoint and at STOMP connect. `/auth/refresh` still works, and
   still refuses an access token.
5. STOMP connect without a token, or with a bad one, is refused, including through the `STOMP` command.
6. A customer cannot subscribe to another customer's order or to a wildcard, and cannot SEND. The
   owner and staff can subscribe.
7. No accounts are seeded without a dev, local or test profile, or when `prod` is also active.
8. The bootstrap admin is created once, never when an admin exists, and never with a weak password.
9. The default secret is refused with no profile.
10. The audit history shows customer, customer, warehouse for create, pay, ship, and `system` for the
    timeout job. Registering as `system` is refused.

## Known limits

- An open WebSocket stays connected after its token expires. New connections are checked.
- A database that was already started with the old code keeps its `admin/admin` account. Remove it by
  hand before real use.
- `src/main/resources/keys/private_key.pem` is committed to git. It is used only if RS256 is enabled,
  and must be replaced before that.

## Left to the builder

Class and method names, and how the tests are split between unit and integration.
