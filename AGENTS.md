# AGENT.md — Rules for AI Agents Working on This Project

Rules any agent (or human) must follow when implementing features or refactoring in this
repository. Violating these has caused real wasted cycles in past sessions; each rule exists
for a reason. Deeper background lives in `docs/development-pitfalls.md` and
`docs/constitution.md`.

## 1. Project snapshot

- Spring Boot 3.5 / Java 21 modular monolith: `domain` → `application` → `infrastructure` → `web`
- PostgreSQL (runtime, and tests on GitHub) / H2 (local tests); Flyway migrations; JWT auth; STOMP WebSocket; OpenAPI via springdoc
- Current state: all 10 PRD gaps resolved, 647 green tests. Do not regress these.
- PRD user stories are the source of truth (`docs/prd.md`); compliance status in
  `docs/prd-compliance-gap-report.md`

## 2. Workflow (mandatory)

1. **Plan before code**: confirm scope, endpoint contract changes, and the exact behavior list
   to test with the user before writing the first test.
2. **TDD, vertical slices**: one RED test -> minimal GREEN -> next. Never write all tests first.
3. **Unit-test pure logic first** (validators, limiters, mappers, guards): plain JUnit against the
   class, then wire and add an integration test. Integration boots cost ~20s; unit tests ~ms.
4. **Never refactor while RED.**
5. After finishing: run the full suite, update docs (section 6), propose a commit message.

## 3. Build & verification hygiene

- Incremental compilation here is unreliable: after editing `src/main`, use
  `mvn clean test -Dtest=X` (not plain `mvn test`).
- Never suppress Maven output while iterating; compile errors have been misread as test failures.
- Identical `Time elapsed` across runs = stale surefire report; suspect staleness before logic.

## 4. Architecture rules (hexagonal / DDD / CQRS)

- Application handlers depend only on ports (`application/ports`) and domain repository
  interfaces — never on infrastructure classes directly. Add an adapter instead
  (pattern: `PaymentFailureNotifier` port -> `WebSocketPaymentFailureNotifier` adapter).
- Domain state machine lives in `OrderStatus.canTransitionTo`; never bypass it.
- A change to an order and its stock runs in one `RetryingTransaction`; stock moves through `OrderStock`
  and `Product` only. Publish order events with `DomainEventPublisher` inside that transaction.
- New write flows = command + handler under `application`; new reads = query + handler.
- Photos: `ProductImages` holds the rules, files go through the port `ProductImageFiles`. Build product responses with
  `ProductResponses`, so that they include the photos. Lock the product, but never change it, when its photos change.
- WebSocket pushes go through `OrderWebSocketService`: broadcast `/topic/orders/{id}`
  and, for staff, `/topic/orders` (`publishToStaff` for what only they need); private `/user/queue/orders`. Document new payload shapes in `contracts/ws/asyncapi-ws.md`.
- Real money: only `ConfirmPaymentCommandHandler` may make an order paid, with news that comes from the payment service
  itself (a signed callback, or an answer to our own question). Talk to it only through the port `PaymentGateway`, and
  never inside a transaction. Match on its own order id: our reference in a callback is not signed.
- Refunds: only `RefundPaymentCommandHandler` asks for one. It saves `REQUESTED` before it asks, and asks again only after
  a clear refusal. A refund whose result is unknown is looked up, never repeated.
- Push messages on phones: write them with `PushMessages.add` in the transaction that changes the order; only
  `PushDeliveryJob` talks to Google. Describe every type in `contracts/push/notifications.md`, and never put names,
  products, prices or addresses in one.

## 5. API & contract-first rules

- **Any REST change requires regenerating the committed contract**: run
  `mvn test -Dtest=OpenApiContractExportTest` — it writes `contracts/api/openapi.yaml` inside
  the shared `contracts/` git submodule.
- **Submodule commit ritual** (never skip the pointer bump):
  1. `cd contracts && git add . && git commit -m "contract: <what>" && git push`
  2. `cd .. && git add contracts && git commit -m "chore: bump contracts" && git push`
- Never edit files inside `contracts/` by hand (except `prd/`, which maintainers may update via
  PR to the shared repo); they are generated or owned by the backend.
- Annotate every controller with `@Tag`/`@Operation`/`@ApiResponse` and every DTO field with
  `@Schema` (including validation constraints). Undocumented endpoints are a defect.
- Response fields that are never null get `requiredMode = REQUIRED`. Clients are generated from this, so
  `OpenApiContractTest` lists the few that can be null. 4xx answers are described as `ApiError` automatically.
- Frontends are driven by the contract, not by reading code. Breaking contract changes must be
  flagged in the changelog.
- Error responses always use the standard body (`ApiError` schema): timestamp/status/error/
  message/path. Use `ResourceNotFoundException` for missing entities (404), let domain
  `IllegalStateException` surface as 409.

### Exception -> HTTP status mapping (do not break)

| Exception | Status |
|---|---|
| MethodArgumentNotValidException | 400 |
| HttpMessageNotReadableException, MultipartException, MissingServletRequestPartException | 400 |
| MaxUploadSizeExceededException | 413 |
| HttpMediaTypeNotSupportedException | 415 |
| HttpRequestMethodNotSupportedException | 405 |
| IllegalArgumentException | 400 |
| IllegalStateException | 409 |
| ResourceNotFoundException | 404 |
| AccessDeniedException | 403 |
| AuthenticationException | 401 |
| PaymentUnavailableException | 503 |

- Gotcha: the blanket `Exception` handler swallows Spring Security exceptions unless dedicated
  handlers exist. New security mechanisms require rechecking this mapping.

## 6. Security rules

- Every new endpoint needs explicit authorization (URL rule in `SecurityConfig` or
  `@PreAuthorize`). Default is authenticated; admin-only areas additionally guarded.
- Roles: ADMIN > WAREHOUSE > CUSTOMER. Customers are always scoped to their own data via
  ownership checks; staff endpoints that need cross-customer visibility must be explicit
  (see `/api/fulfillment/orders`).
- Ownership is checked in application handlers, before any change: commands and queries on a single
  order take a `Requester`, and missing and foreign orders give the same 404.
- New WebSocket destinations must be allowed in `StompJwtChannelInterceptor`; the default is refusal.
- Password policy and login rate limiting exist — do not weaken them; extend them for new
  credential surfaces. Tokens are issued through `LoginSessions` only.
- Never log keys, client secrets or messages of the payment service. Simulated payments exist only in `DevelopmentProfiles`.
- Never allow the default `jwt.secret` or demo accounts outside `DevelopmentProfiles`; `JwtSecretGuard`
  fails startup by design.

## 7. Testing conventions

- Seeded accounts (from `DevelopmentAccountSeeder`, only under `dev`/`local`/`test`): `admin/admin`, `warehouse/warehouse`,
  `customer/customer`. Helper: `TestAuthHelper.obtainAccessToken(...)`.
- Orders in tests: `TestOrders.create` or `TestOrders.ADDRESS_JSON` when the address does not matter.
- SQL fixtures live in `src/test/resources/*-test-data.sql` using the DELETE+INSERT pattern;
  create a new fixture per feature, do not mutate shared ones mid-suite.
- SQL in fixtures must run on H2 and PostgreSQL: `CURRENT_TIMESTAMP - INTERVAL '5' MINUTE`, not `DATEADD`.
  Tests use the addresses clients use, with `/api`; controllers must not repeat it.
- Ids are server-generated UUIDs — always capture ids from create responses; never assume
  client-chosen ids work.
- Derive expected values from domain rules (e.g., revisions count = number of state transitions),
  don't guess.
- State preconditions of every test explicitly (which account owns what, which fixture ran).

## 8. Persistence gotchas

- APIs expose external ids (`external_id` columns); internal Long ids are JPA/Envers keys.
- Envers queries return `Object[] {entity, AuditRevisionEntity, RevisionType}` tuples — not lists.
- Audited entities: Order, OrderItem, Product (`products_aud`, `orders_aud`, `revinfo` tables;
  a new column on an audited entity goes into its `_aud` table too).
- Schema changes are new files in `src/main/resources/db/migration`. Never edit a released migration.

## 9. Documentation duties (part of Definition of Done)

- Feature work: update `README.md` (features/endpoints/config/test count) and add a `CHANGELOG.md`
  entry under `[Unreleased]`.
- Significant architectural/design decisions: add an ADR in `docs/adr/`
  (`YYYY-MM-DD-short-title.md`, Status/Context/Decision/Consequences). Mark superseded ADRs
  with a link to their successor.
- Discovered project quirks: add them to `docs/development-pitfalls.md` so nobody rediscovers them.
- PRD-visible behavior changes: update `docs/prd-compliance-gap-report.md` if it affects gap status.

## 10. Definition of Done

- [ ] Full suite green from a clean build (`mvn clean verify`, which checks domain coverage), and the GitHub run green on
      PostgreSQL
- [ ] `openapi.yaml` regenerated in `contracts/` (submodule committed and pointer bumped) if any
      API surface changed
- [ ] New endpoints annotated, authorized, and covered by integration tests through public interfaces
- [ ] Docs updated per section 9
- [ ] Commit message follows conventional commits (`feat:`, `fix:`, `chore:`, ...) with a body
      explaining why
