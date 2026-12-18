# PayLink integration review — Members 1, 2 and 3

**Review date:** 18 December 2026  
**Source:** the newly supplied `PayLink(1).zip` snapshot  
**Scope:** integration and cross-module correctness for Members 1–3. Member 1-owned source files and migrations were treated as read-only. Changes, where made, were limited to Member 2/3 code and this review documentation.

## 1. Executive result

The new archive is substantially newer than the earlier ZIP. In particular, it contains `V2__create_core_tables.sql`, persistent account/wallet code, and a working implementation of the standalone `Wallet` domain class. Therefore, the old report that Wallet methods all threw `UnsupportedOperationException` does not describe this snapshot.

**The three modules are not yet end-to-end integrated.** Member 1's account/wallet foundation exists and the Member 3 biller adapters/fee engine work in focused tests, but the Payment Processing Spring module is still missing its database adapters and authenticated-actor provider. Payment API controllers are conditional on these dependencies and therefore are not registered in the current application context. The project cannot yet complete a real database-backed bill inquiry/payment flow.

### Readiness by area

| Area | Current state | Notes |
|---|---|---|
| Member 1 — account persistence | Implemented in source | User and wallet entities/repositories, registration, verification, block/unblock services |
| Member 1 — wallet persistence | Implemented in source | Top-up, holds, capture/release, ledger-derived balances, optimistic locking and audit integration |
| Member 2 — state machine/domain | Implemented | State transition validation and payment aggregate/history model exist |
| Member 2 — fraud checks | Implemented behind persistence ports | Chain and rules exist; the provider queries need a real PaymentRepository implementation |
| Member 2 — payment orchestration | Implemented behind ports | Not active end-to-end because persistence/authentication ports are missing |
| Member 2 — wallet/account bridges | Added | New adapters delegate into Member 1 services; no Member 1 source was changed |
| Member 3 — biller adapters | Implemented for three live mock billers | ElectroCo, AquaCo, TopUpNet; NetCo remains disabled/optional |
| Member 3 — fee strategies | Implemented | Fixed, percentage, tiered and configured promotion behavior |
| Member 3 — commission persistence/credit | Adapter implementation added | Needs SQL Server verification and agent account/wallet provisioning |
| Catalog persistence/admin configuration | Incomplete | Current catalog is in-memory and only read endpoints are exposed |
| Full Spring/Maven/SQL Server integration | Not verified | Maven and Docker are unavailable in the review environment |

## 2. Files changed within the allowed scope

### Member 2

- `src/main/java/com/paylink/payment/PaymentModuleConfiguration.java` — aligned Spring property names with `application.yml`; corrected seconds/minutes to `Duration`; uses the Compose callback URL override.
- `src/main/java/com/paylink/payment/TopUpNetCallbackController.java` — accepts the `TOPUPNET_CALLBACK_TOKEN` environment variable used by Compose, with a local-only development fallback.
- `src/main/java/com/paylink/payment/adapter/WalletServiceHoldAdapter.java` — bridges `WalletHoldPort` to Member 1's persistent `WalletService` and requires an existing payment transaction.
- `src/main/java/com/paylink/payment/adapter/AccountServicePaymentAdapter.java` — implements the payment execution context and fraud account-block port using Member 1's `AccountService` and persisted user data.

### Member 3

- `src/main/java/com/paylink/integration/BillerIntegrationConfiguration.java` — aligns biller timeout and environment/property names; maps the ElectroCo signing secret used by Compose.
- `src/main/java/com/paylink/fees/FeeModuleConfiguration.java` — aligns fee and commission property names with `application.yml` and supports an explicitly configured promotion.
- `src/main/java/com/paylink/fees/Promotion.java` and `FeeCalculator.java` — validate/normalize promotion data and match biller codes case-insensitively.
- `src/main/java/com/paylink/fees/AgentCommissionService.java` — commission operation is transactional.
- `src/main/java/com/paylink/fees/persistence/*` — adds JPA commission persistence and a wallet-ledger credit adapter using the existing `paylink.commissions`, `paylink.ledger_entries`, `paylink.wallets` and audit service contracts.
- `src/main/java/com/paylink/catalog/BillerCatalogService.java` — keeps NetCo inactive until its optional batch adapter exists, avoiding advertising an unpayable service.

The full current code should be treated as authoritative; this list is the integration work covered in this review, not a statement that every file listed above was newly authored in this review session.

## 3. Member 1 integration contract

### What exists in the archive

- Flyway migrations `V1__create_paylink_schema.sql` and `V2__create_core_tables.sql`.
- `AccountService`, `UserEntity`, `UserRepository`, account API request/response types.
- `WalletService`, `WalletEntity`, `WalletRepository`, `HoldEntity`/repository, `LedgerEntryEntity`/repository, wallet top-up entity/repository and top-up strategies.
- `AuditLogService` and persistence support.
- Optimistic locking on wallet lookup/update through the repository's versioned query.
- `WalletService.placeHold`, `captureHold`, and `releaseHold`.

### Integration now supplied from Member 2

`WalletServiceHoldAdapter` delegates the payment-facing hold port to Member 1's service. Its `Propagation.MANDATORY` transaction requirement is intentional: hold and capture/release must be part of the payment database transaction, not an independent commit.

`AccountServicePaymentAdapter` loads the verification level, account status and temporary block expiry from the database-backed account service. Payment requests do not get to supply their own trusted verification/block state.

### Remaining Member 1 work / confirmations

1. Provide the authenticated actor provider (`PaymentActorProvider`) from the actual login/security context. It must identify the customer/agent/support/admin and must not trust a user ID or role sent in an ordinary request body.
2. Add authentication and role authorization to account and wallet endpoints. The current controllers accept path IDs and, for some administrative operations, actor IDs from request parameters/body; no Spring Security dependency or authorization filter is present in `pom.xml`.
3. Replace the optional `PENDING_PASSWORD_HASH` behavior with real server-side password hashing and a secure registration/login flow. The registration DTO currently accepts a field named `passwordHash` from the caller; that is not a safe authentication design.
4. Define how Agent, Admin and SupportEmployee accounts are provisioned. `AccountService.registerCustomer` only creates CUSTOMER accounts and wallets. Commission credit requires an existing AGENT user with an EGP wallet.
5. Confirm the system actor identity/audit convention for automated fraud blocks. The Member 2 bridge currently calls `blockAccount(..., actorId = null)`; audit schema permits a null actor, but the team should explicitly approve and document this system-action behavior.
6. Run SQL Server integration tests for wallet optimistic locking and transaction rollback. The in-memory `WalletTest` and repository-mocked service tests do not prove the SQL Server version/locking behavior under real concurrent transactions.
7. Ensure the target database itself exists before Flyway connects. V1 creates the `paylink` schema inside a database; it does not create the SQL Server database named `paylink`.

## 4. Member 2 integration gaps

### Critical missing persistence adapters

These are interfaces only; no concrete Spring Data/JPA implementations are in the uploaded source:

- `PaymentRepository`
- `PaymentInquiryRepository`
- `PaymentHistoryRepository`

The repository contracts describe the expected atomicity and locking, but a Java interface is not a database implementation. The payment/fraud beans are conditioned on these interfaces. Without implementations, the payment processor, inquiry service, callback service and support-history service are not created.

### Authentication dependency

`PaymentActorProvider` is also an interface without an implementation. `PaymentController` is annotated with `@ConditionalOnBean` for this provider and the payment services. Consequently the following routes are currently not available in the application context:

- `POST /api/payments/inquiries`
- `POST /api/payments`
- `GET /api/support/payments/{paymentReference}`
- `POST /api/payments/callbacks/topupnet` (the callback controller is conditional on the callback service)

This is deliberate fail-closed behavior; do not add a fake actor provider or accept customer/agent IDs as authentication.

### Schema gap between Member 1 V2 and Member 2 requirements

V2 creates 19 tables. It does not create the persistence objects needed by the current Member 2 ports and requirements:

- `idempotency_keys` with request hash, payment ID, stored original response and retention/expiry.
- `payment_state_history`.
- Persistent biller exchange/request/response history.
- Callback attempt/log history.
- Durable `requery_tasks`.

The current `payments` table also does not include several properties represented by the Payment aggregate/requirements, such as biller/service code/type and reference data, serialized biller inputs, callback deadline, `waiting_for_reconciliation`, and `biller_error_code` (it has a `failure_reason` column). The `bill_inquiries` table is similarly narrower than the `PaymentInquiry` object: it does not hold the biller/service codes, biller/customer references, provider input JSON, fee and quoted total needed by the current service.

There is a direct idempotency design conflict: V2 enforces `UNIQUE(customer_id, idempotency_key)` on `payments`, while Requirements.md AMB-07 calls for a separate `idempotency_keys` table containing request hash and original response. Member 1 and Member 2 need to agree on a forward-only V3 migration and one source of truth. Do not edit V1/V2 in place; add a new migration after schema agreement.

### Runtime durability

The callback deadline and unknown-payment retries currently use `ScheduledExecutorService` in process memory. A process/container restart loses scheduled work. `callback_deadline` and `requery_tasks` need to be persisted, and a startup/recovery worker must recreate pending deadlines/re-queries. The current repository contract alone does not provide this durability.

### Domain/event boundary

Payment transactions raise `PaymentCompletedEvent` and `PaymentFailedEvent` using Spring's `ApplicationEventPublisher`. That is an in-process event, not RabbitMQ publishing. The RabbitMQ after-commit listener/worker belongs to Member 4 and is still required before notifications are delivered.

## 5. Member 3 integration status

### Biller adapters

The factory currently registers `ELECTROCO`, `AQUACO`, and `TOPUPNET`:

- ElectroCo: REST/JSON v2, piaster conversion and HMAC request signing.
- AquaCo: XML/SOAP-style requests, provider error mapping and local overpayment rejection.
- TopUpNet: REST/JSON, `ACCEPTED` outcome and callback/status-query support.

The shared HTTP base sets both connection and request timeouts. The application property is `paylink.biller.timeout-seconds`; Docker overrides the biller base URLs. Mock server routes were exercised successfully in the review (see validation section).

NetCo is deliberately inactive in the catalog and absent from the factory until the optional daily CSV batch integration exists. It must not be presented as a currently payable biller.

### Fees and promotions

The fee engine supports:

- Electricity/water fixed fee: 2.50 EGP.
- Mobile: 1.5%, minimum 1.00 EGP.
- Internet: 2.00 EGP for amounts through 200.00 EGP, otherwise 4.00 EGP.
- A configured biller-specific promotion with inclusive start/end dates and case-normalized biller code.

The current runtime rules come from `application.yml`, not from the `fee_policies`, `fee_policy_tiers` and `promotions` tables. Admin editing/runtime updates are not implemented. There is no V3 biller/fee seed migration in this archive; catalog entries are currently in-memory defaults.

### Agent commission

The 40% commission calculator exists. JPA adapters now persist the commission and credit the agent's available wallet ledger using the existing shared schema. This is structurally wired to Member 1's wallet/ledger entities but has not been verified against a live SQL Server database. It also requires a valid AGENT account and wallet to exist first.

## 6. Database and deployment findings

1. `application.yml` Docker profile connects directly to database `paylink`.
2. `compose.yaml` starts a SQL Server container, but it does not issue `CREATE DATABASE paylink` and no initialization script creates it.
3. Flyway V1 creates only schema `paylink` inside the selected database. A fresh Compose volume therefore needs the database created before the app starts; otherwise the app cannot connect to the configured database to run V1/V2.
4. The Compose app uses the Docker profile and maps biller URLs/secrets into the environment; the property-name mismatches found in the app code were aligned in this reviewed source.
5. The local profile uses SQL Server integrated authentication. On Windows this requires the Microsoft JDBC integrated-authentication native component and driver setup. Docker profile is the more repeatable team test route once database creation is handled.
6. `.github/workflows/ci.yml` runs Maven with `-Dmaven.test.failure.ignore=true`. That flag can let CI succeed even when tests fail. Member 4/DevOps should remove it so test failures fail the job.
7. The POM includes Checkstyle but has no JaCoCo coverage gate, Testcontainers, or dedicated SQL Server integration-test profile. The 70% package coverage goal and the 100-payment/second load test remain unverified/not configured here.

## 7. Validation actually performed

### Passed in this review environment

- Java 21 compiler smoke test of the dependency-free production Wallet and PaymentStateMachine classes.
- Wallet domain smoke: top-up, exact balances, hold, capture, release idempotence, and 100 rounds of two concurrent 300.00 EGP holds against 400.00 EGP available; exactly one hold succeeded each round and available balance never became negative.
- Fee strategy smoke: fixed fee, mobile percentage/minimum, tier boundary at 200.00 EGP, and case-insensitive active promotion.
- HTTP smoke against the actual `mocks/server.py` processes:
  - ElectroCo inquiry and payment.
  - AquaCo inquiry and payment.
  - TopUpNet inquiry, accepted payment, callback delivery, callback token header and payment reference payload.
- `python -m py_compile mocks/server.py`.
- YAML parsing of `application.yml` (three YAML documents), `compose.yaml`, and `.github/workflows/ci.yml`.
- XML parsing of `pom.xml`.
- ZIP source protection check: 43 files in Member 1's account, wallet, audit, config, migration and account/wallet test areas matched the uploaded ZIP byte-for-byte; no missing protected files.

### Not run / not claimed

- `mvn clean verify`, JUnit, Checkstyle Maven lifecycle, and Spring Boot application startup.
- Flyway migration execution or Hibernate schema validation on SQL Server.
- End-to-end payment API tests, because payment persistence and authenticated actor beans are absent.
- Real DB concurrency tests, commission-credit transaction tests, restart/recovery tests, or Docker Compose startup.

The review container has Java 21 and `javac`, but no Maven/Maven Wrapper, no Docker/Podman, and no access to download Maven dependencies. Therefore this report does **not** claim a green full Maven build or a green SQL Server runtime.

## 8. Test plan for the team on Windows

### A. Build and run automated tests

From the extracted project root in PowerShell:

```powershell
java -version
mvn -version
mvn clean verify
```

Run the member suites independently while fixing failures:

```powershell
mvn -Dtest="AccountServiceTest,WalletTest,WalletServiceTest" test
mvn -Dtest="BillerCatalogServiceTest,BillerCatalogControllerTest,FeeCalculatorTest,CommissionCalculatorTest,BillerAdapterContractTest,BillerAdapterFactoryTest,UnknownPaymentRetrySchedulerTest" test
mvn -Dtest="PaymentStateMachineTest,PaymentAggregateTest,PaymentLateCallbackTest,PaymentProcessingServiceTest,BillInquiryServiceValidationTest,AccountStatusCheckHandlerTest,DailyLimitCheckHandlerTest,VelocityCheckHandlerTest,PersistentVelocityCheckHandlerTest" test
```

The `com.paylink.pending.*` tests are currently skipped placeholders; skipped tests are not evidence that those features pass. Confirm the output's `Failures`, `Errors` and `Skipped` counts. Do not use a CI command that ignores test failures.

### B. Prepare a fresh SQL Server database with Docker Compose

1. Copy `.env.example` to `.env` and replace all placeholder secrets/passwords with local-only values.
2. Start the database and biller mocks first:

```powershell
Copy-Item .env.example .env
# Edit .env before continuing.
docker compose up -d database electroco-mock aquaco-mock topupnet-mock
```

3. Create the database before starting the app. Use the actual password from `.env` in the command:

```powershell
docker compose exec database /opt/mssql-tools18/bin/sqlcmd -C -S localhost -U sa -P "<DB_SA_PASSWORD>" -Q "IF DB_ID('paylink') IS NULL CREATE DATABASE paylink"
```

4. Start the app after the database exists:

```powershell
docker compose up --build -d app
docker compose ps
docker compose logs -f app
```

5. Check health:

```powershell
Invoke-RestMethod http://localhost:8080/actuator/health
```

If Flyway or Hibernate reports missing columns/tables, stop here and resolve the M2 V3 schema/persistence contract before trying to test payments. Do not patch V1/V2 manually.

### C. Test the currently exposed Member 1 and Member 3 endpoints

List active billers and services:

```powershell
Invoke-RestMethod http://localhost:8080/api/catalog/billers
Invoke-RestMethod http://localhost:8080/api/catalog/billers/ELECTROCO/services
Invoke-RestMethod http://localhost:8080/api/catalog/billers/AQUACO/services
Invoke-RestMethod http://localhost:8080/api/catalog/billers/TOPUPNET/services
```

NetCo should not appear in the active list until its batch adapter is implemented.

Register a local test customer (do not expose this unauthenticated test endpoint publicly):

```powershell
$account = Invoke-RestMethod -Method Post `
  -Uri http://localhost:8080/api/v1/accounts/register `
  -ContentType 'application/json' `
  -Body '{"fullName":"Test Customer","phone":"01000000001","email":"test1@example.local","passwordHash":"LOCAL_TEST_ONLY"}'
$account
```

Use the returned `userId` for a simulated card top-up:

```powershell
$userId = $account.userId
$topup = Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8080/api/v1/wallets/$userId/top-up" `
  -ContentType 'application/json' `
  -Body '{"amount":100.00,"source":"SIMULATED_CARD","externalReference":"LOCAL-TOPUP-001"}'
$topup
Invoke-RestMethod "http://localhost:8080/api/v1/wallets/$userId"
Invoke-RestMethod "http://localhost:8080/api/v1/wallets/$userId/ledger"
```

The account and wallet endpoints currently lack authentication/authorization, so use only on an isolated local environment until Member 1 completes security.

### D. Test payment orchestration only after the blockers are supplied

Do not expect `/api/payments/inquiries`, `/api/payments`, support history, or the TopUpNet callback endpoint to exist until all of the following are wired:

- Implementations of `PaymentRepository`, `PaymentInquiryRepository` and `PaymentHistoryRepository` plus a forward-only migration for their required columns/history tables/idempotency records.
- Authenticated `PaymentActorProvider`.
- Seeded/persistent biller/service catalog and customer/agent test records.
- SQL Server startup/schema validation succeeds.

Then test in this order:

1. Create inquiry with an authenticated customer and check bill amount, fee and total.
2. Pay with `Idempotency-Key: <unique-value>` and the stored `inquiry_id`/`expected_total`.
3. Repeat the same request/key and verify HTTP 200, `Idempotent-Replay: true`, same payment reference, and no additional hold/biller call/ledger entry.
4. Repeat the same key with a changed body and verify HTTP 409 `IDEMPOTENCY_CONFLICT`.
5. Force insufficient funds and verify rejection without biller call or active hold.
6. Force ElectroCo/AquaCo confirmed rejection and verify hold release and final state.
7. Force a biller timeout and verify `UNKNOWN` retains the hold; then test status re-query at T+1/T+5/T+15 and eventual reconciliation status.
8. For TopUpNet, verify `ACCEPTED` remains `SENT_TO_BILLER`, a valid callback completes once, duplicate callbacks are logged/ignored, and a callback after the deadline cannot resolve `UNKNOWN` (status query must resolve it).
9. Test agent payment only after an AGENT user and wallet exist; verify a single 40% commission credit appears in the agent's available ledger.
10. Query support history and verify state, biller exchange, callbacks, re-query, wallet ledger and notification history are chronological.

## 9. Remaining work grouped by member

### Member 1 — must finish/confirm

- Authentication, password hashing, login/session/JWT and role-based authorization for Customer, Agent, Admin and SupportEmployee.
- Agent/Admin/Support account provisioning and agent wallet creation.
- System-actor audit convention for automated account blocks.
- SQL Server integration tests for Flyway V1/V2, Hibernate validation, wallet transaction rollback and real optimistic-lock concurrency.
- Database creation/bootstrap for the configured `paylink` database (coordinate with the DevOps owner).

### Member 2 — must finish

- Implement `PaymentRepository`, `PaymentInquiryRepository`, `PaymentHistoryRepository` against a new forward-only migration, and test lock/idempotency semantics on SQL Server.
- Resolve AMB-07's separate idempotency table vs. V2's payment-column unique key.
- Persist all extra `PaymentInquiry`/`Payment` data and create state history, biller exchange history, callback logs and `requery_tasks` tables.
- Implement durable callback-deadline/re-query scheduling and restart recovery.
- Add integration/API tests for actual controllers and the full payment/hold/provider/commission flow.
- Coordinate with Member 1 for the real `PaymentActorProvider` and with Member 4 for post-commit event/notification history.
- Add Could-scope refund request and daily totals endpoints only if required by the team/instructor; they are not part of the current executable flow.

### Member 3 — must finish

- Persist catalog, billers, services, fee policies, fee tiers and promotions; add the missing V3 seed/config migration after schema agreement.
- Add admin catalog/config endpoints with role guards and tests for enable/disable/update behavior.
- Verify the commission JPA adapter against SQL Server and an actually provisioned AGENT wallet; add duplicate/concurrent completion tests.
- Add durable retry task storage/recovery in coordination with Member 2; current retry scheduling is in-process only.
- Implement NetCo CSV batch adapter only if the optional requirement is selected; otherwise keep it disabled.
- Add adapter tests for malformed responses, provider codes, signatures, timeout and all mock fault modes.

### Cross-team / Member 4 / DevOps (outside the requested code ownership)

- Add RabbitMQ and an after-commit listener/outbox for `PaymentCompletedEvent`/`PaymentFailedEvent`; wire notification persistence and retries.
- Remove `-Dmaven.test.failure.ignore=true` from CI.
- Add Testcontainers or a dedicated SQL Server integration profile, JaCoCo coverage enforcement and the required 100 payments/sec load test.
- Add a database initialization script/service so a fresh `docker compose up` creates `paylink` before Flyway starts.

---

**Bottom line:** Member 1's account/wallet Java implementation and Member 3's three live biller adapters/fee strategies have useful executable components, and the allowed M2/M3 bridges/configuration are now in place. However, a production-style end-to-end payment cannot be claimed until Member 2's persistence adapters/schema and Member 1's authentication provider are implemented and exercised against SQL Server. The Member 1 source files were not changed in this review.
