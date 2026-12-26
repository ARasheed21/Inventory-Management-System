# Push Notifications Implementation Plan (backend)

**Goal:** Customers get a push message when time to pay runs out, and when an order is shipped or delivered.

**Architecture:** the port `PushDevices` stores who receives messages. A listener and a job write to an outbox
(`push_messages`), and `PushDeliveryJob` sends from it through `PushSender`, which is Google or the log.

**Tech Stack:** Spring Boot 3.5, Java 21, JdbcTemplate, `google-auth-library-oauth2-http`, `RestClient`, Flyway.

**Spec:** `docs/superpowers/specs/2026-12-26-order-push-notifications-design.md` (approved)

## Global Constraints

- One failing test, then the minimal code, then the next test (AGENTS.md section 2).
- `domain` and `application` never depend on `infrastructure` or `web`.
- SQL runs on H2 and PostgreSQL. The new migration is `V7`.
- No HTTP call inside a transaction. A slow Google must not delay the job that expires reservations.

## Review Focus

- Logout while a registration is on its way: no device may stay behind, and no 500.
- The same phone, another login: the first customer's messages must not reach the second.
- A rolled back order leaves no message. Two runs of a job make one message.
- Shipped, retried after the order was delivered: must not replace the newer message.
- A single message that always fails must not hold up the others.

## Tasks

- [x] 1. `sid` in access tokens, `V7`, `PushDevices`, the two calls. Test: `DeviceIntegrationTest`
- [x] 2. The outbox: `PushMessages`, `OrderPushListener`, `PaymentReminderJob`. Test: `PushMessagesIntegrationTest`
- [x] 3. `PushDeliveryJob`: order, pause, retry, gone addresses. Tests: `PushDeliveryJobTest`, `PushMessagesIntegrationTest`
- [x] 4. `FcmPushSender` against a local stand-in, `LoggingPushSender`, settings. Tests: `FcmPushSenderTest`, `PushConfigTest`
- [x] 5. Contract, README, CHANGELOG, ADR, pitfalls; review of the whole branch
