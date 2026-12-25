# Security defaults are closed

Status: Accepted, 2026-12-25

## Context

A review before opening the system to users found that several protections failed open. Ownership was
checked after an order had been changed. Any signed token worked as an access token. WebSocket
connections without a token were accepted. Demo accounts and the default signing secret were blocked
only when a `prod` profile was named, so forgetting the profile switched them on.

## Decision

- **Ownership lives in the application handlers.** Commands and queries on one order carry a
  `Requester`, and `OrderAccess` loads the order or fails with the same 404 for missing and foreign
  orders. Controllers do not check ownership.
- **The default `JwtDecoder` accepts access tokens only.** Refresh tokens have their own decoder, used
  only by `/auth/refresh`.
- **The STOMP interceptor allows a short list and refuses the rest.** Clients never send, and order
  topics are limited to the owner and staff.
- **A server counts as real unless it says otherwise.** `DevelopmentProfiles` is the one definition of
  a development machine: `dev`, `local` or `test`, and never together with `prod` or `production`.
  Demo accounts and the default secret depend on it, and any other server refuses to start while a demo
  account still has its well-known password.
- **The first admin comes from `BOOTSTRAP_ADMIN_*` settings**, only while no admin exists.

Spring Security's `@EnableWebSocketSecurity` was considered for the STOMP rules. It adds a dependency
and requires a CSRF token that the current clients do not send.

## Consequences

- Starting without a profile now fails until `JWT_SECRET` is set.
- New WebSocket destinations must be added to `StompJwtChannelInterceptor`, or clients cannot use them.
- New commands and queries on a single order must take a `Requester`.
- An open WebSocket outlives its token. Access is checked at connect and at subscribe.
