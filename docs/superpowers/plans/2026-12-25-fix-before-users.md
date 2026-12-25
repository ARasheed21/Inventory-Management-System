# Fix Before Any Users Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Close the phase 1 security gaps: cross-user order changes, token misuse, open WebSockets, demo accounts in production, and an anonymous audit trail.

**Architecture:** The caller travels into the application handlers as a `Requester`. The default `JwtDecoder` accepts access tokens only. The STOMP channel interceptor denies by default. Demo accounts and the default secret share one "development only" profile rule.

**Tech Stack:** Spring Boot 3.5, Java 21, Spring Security, Spring Messaging, Hibernate Envers, JUnit 5.

**Spec:** `docs/superpowers/specs/2026-12-25-fix-before-users-design.md`

**Execution:** in one session, task by task, then a review of the whole branch.

## Global Constraints

- One failing test, then the minimal code, then the next test (AGENTS.md section 2).
- `application` never depends on `infrastructure` or `web` (`ArchitectureTest`).
- A missing order and someone else's order give the same 404 body: `Order not found: <id>`.
- Development-only profile rule: `(dev | local | test) & !prod & !production`.
- No new dependencies.
- After editing `src/main`: `mvn clean`, `mkdir -p target/uds`, then `mvn test` with
  `JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=target/uds` on this PC.

## Review Focus

- A stranger's payment attempt on an *expired* order must not send the owner `PAYMENT_FAILED` (Task 1).
- A token with no `type` claim is refused, not treated as an access token (Task 2).
- SUBSCRIBE sent without any CONNECT is refused (Task 3).
- The bootstrap username already belongs to a customer: startup fails with a clear message and the
  customer is not promoted (Task 4).
- Only some of the three bootstrap variables are set: startup fails and names them (Task 4).

---

### Task 1: Ownership inside the handlers

**Files:** create `application/Requester.java`, `application/handlers/OrderAccess.java`; modify the pay
and cancel commands, `GetOrderQuery`, their handlers, `OrderController`. Tests:
`application/OrderOwnershipTest.java`, `web/CrossUserOrderAccessIntegrationTest.java`; update callers in
`OrderApplicationHandlersTest` and `OrderLifecycleE2ETest`.

**Produces:**
- `record Requester(String username, boolean canAccessAllOrders)` with `boolean mayAccess(Order order)`
- `ProcessPaymentCommand(String orderId, Requester requester)`, `CancelOrderCommand(String orderId, Requester requester)`, `GetOrderQuery(String orderId, Requester requester)`
- `OrderAccess.load(OrderRepository, String orderId, Requester) -> Order`, throwing `ResourceNotFoundException`

- [ ] HTTP: a stranger's pay returns 404 and the order is still `PENDING` for its owner. Watch it fail, then fix.
- [ ] Unit: a stranger's pay on an expired order throws `ResourceNotFoundException` and never calls the notifier.
- [ ] HTTP: a stranger's cancel returns 404 and the order is still `PENDING`.
- [ ] HTTP: an admin can pay and cancel a customer's order.
- [ ] HTTP: get, status, pay and cancel on a missing order all return 404.
- [ ] Remove `assertOwnership`. Document 404 on the four endpoints. Commit.

### Task 2: Access and refresh tokens are not interchangeable

**Files:** create `infrastructure/security/TokenTypeValidator.java`; modify `SecurityConfig`,
`JwtService`, `AuthController`. Tests: `TokenTypeValidatorTest`, `web/TokenMisuseIntegrationTest`.

**Produces:** `TokenTypeValidator(String expectedType) implements OAuth2TokenValidator<Jwt>`; primary bean
`jwtDecoder` (access only); bean `refreshTokenDecoder` (refresh only); `JwtService.decodeRefreshToken(String)`.

- [ ] HTTP: a refresh token on `GET /api/orders` returns 401. Watch it fail, then fix.
- [ ] Unit: a missing or wrong type fails; the expected type passes.
- [ ] HTTP: an access token sent to `/auth/refresh` returns 401; a refresh token still works there.
- [ ] Commit.

### Task 3: WebSocket sign-in and destination rules

**Files:** modify `StompJwtChannelInterceptor`. Tests: `StompJwtChannelInterceptorTest` (unit),
`web/WebSocketSecurityIntegrationTest` (real client).

**Consumes:** `GetOrderQuery`, `Requester`, the access-only `JwtDecoder`.

- [ ] Unit: CONNECT and STOMP without a token, and with a bad token, throw `MessageDeliveryException`.
- [ ] Unit: SUBSCRIBE with no user is refused.
- [ ] Unit: `/user/queue/orders` is allowed; the owner's topic is allowed; another customer's topic,
  wildcards and raw `/queue/...` are refused; staff may use any order topic and `/topic/orders`, not wildcards.
- [ ] Unit: SEND is refused; DISCONNECT, UNSUBSCRIBE and heartbeats pass.
- [ ] Real client: no token and a refresh token cannot connect; a customer never receives another customer's topic.
- [ ] Commit.

### Task 4: Demo accounts, first admin, default secret, reserved name

**Files:** create `DevelopmentProfiles`, `DevelopmentAccountSeeder`, `BootstrapAdminInitializer` in
`infrastructure/security`; modify `UserRegistry`, `JwtSecretGuard`, `AccountJpaEntityRepository`,
`application.yml`, the configuration metadata. Tests: `DevelopmentAccountSeederTest`,
`BootstrapAdminInitializerTest`, `JwtSecretGuardTest`, `RegistrationIntegrationTest`.

**Produces:** `DevelopmentProfiles.EXPRESSION`; properties `security.bootstrap-admin.username|email|password`
from `BOOTSTRAP_ADMIN_USERNAME|EMAIL|PASSWORD`; `AccountJpaEntityRepository.existsAdmin()`.

- [ ] The seeder is absent with no profile, with `prod`, and with `dev,prod`; present with `dev`, `local`, `test`.
- [ ] The guard refuses the default secret with no profile and with `dev,prod`.
- [ ] Bootstrap creates one ADMIN when none exists, and does nothing when one exists or when nothing is configured.
- [ ] Bootstrap fails on a weak password, on partial settings, and on a username already taken.
- [ ] Registering `system` in any letter case returns 409.
- [ ] Remove `spring.security.user`. Commit.

### Task 5: Real author in the audit trail

**Files:** modify `AuditRevisionListener`. Tests: `AuditHistoryIntegrationTest`,
`AuditAndReservationJobIntegrationTest`.

- [ ] Create, pay and ship give the authors customer, customer, warehouse. Watch it fail, then fix.
- [ ] A cancellation by the timeout job has the author `system`.
- [ ] Commit.

### Task 6: Contract, documents, verification, review

- [ ] Regenerate `openapi.yaml`; update `asyncapi-ws.md`, `README.md`, `CHANGELOG.md`, AGENTS.md
  (seeding references), the pitfalls file and the gap report; add an ADR.
- [ ] Full suite from a clean build is green.
- [ ] Commit and push the contract, bump the pointer, push, open a pull request, review the whole
  branch and fix what the review finds.
