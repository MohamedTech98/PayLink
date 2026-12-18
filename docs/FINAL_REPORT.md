# PayLink Final Project Report — Phase 2

**Project:** PayLink — Utility Bill-Payment & Digital Wallet Platform (Backend + Multi-Role Web Portal)  
**Technology Stack:** Java 21, Spring Boot 3.5.7, Spring Security (JWT + BCrypt), Microsoft SQL Server 2022 (`READ_COMMITTED_SNAPSHOT ON`), Flyway (`V1`–`V6`), RabbitMQ 3, Docker Compose, GitHub Actions, JUnit 5 + MockMvc + Failsafe IT  

---

## 1. Executive Summary & Team Ownership

PayLink implements an ACID-safe digital wallet and utility bill-payment platform for Egypt (`ElectroCo`, `AquaCo`, `TopUpNet`, and `NetCo`-extensible catalog). Every balance is derived from immutable double-entry-style `ledger_entries` (never an overwritten balance column), payments follow a strict 8-state machine with idempotency protection, slow/unreliable notification & reconciliation side-effects execute asynchronously over RabbitMQ after database commit, and a responsive multi-role Web Portal serves Customers, Agents, Support Staff, and Administrators at `http://localhost:8080`.

| Member | Phase 1 Lead | Phase 2 Delivered Modules |
|---|---|---|
| **Member 1** | Requirements & Database Foundation | Accounts, JWT + BCrypt Auth & RBAC (`^01\d{9}$` validation), Wallet Ledger, Holds, Top-Ups, Post-Completion Refunds (`FR-27`), Audit Queries, Daily Totals (`FR-28`) |
| **Member 2** | Design & Sequence Flows | Payment Lifecycle & 8-State Machine, Idempotency (`idempotency_keys` + periodic cleanup), Chain-of-Responsibility Fraud Checks, Support Timeline Search |
| **Member 3** | Domain Model & Pricing | Biller Catalog, Strategy Fee Engine (`Fixed`, `Percentage`, `Tiered`), Promotions, Agent Commissions (40%), Hexagonal Biller Adapters (`ElectroCo v2`, `AquaCo`, `TopUpNet`), Re-query Scheduler |
| **Member 4** | DevOps & Quality Lead | RabbitMQ Broker Topology (`AFTER_COMMIT` + TTL Retry + DLQ), Notification Worker, CSV Reconciliation & Discrepancy Review, CI/CD + Local Rollback, Load Testing, Web GUI, ADRs & Final Report |

---

## 2. Architecture Overview & Broker Evolution

PayLink uses a **Hexagonal Modular Monolith** core paired with a **RabbitMQ Event Bus**:
- **Synchronous ACID Core:** `accounts`, `wallet`, `catalog`, `fees`, `fraud`, `payment`, `refunds`, and `admin` collaborate via narrow Java ports inside a single SQL Server 2022 transaction boundary (`paylink` schema, `V1`–`V6`).
- **Hexagonal Outbound Adapters (`integration`):** `BillerPort` and `BillerAdapterFactory` isolate REST/JSON + HMAC-SHA256 (`ElectroCo v2`), SOAP/XML (`AquaCo`), and asynchronous webhook (`TopUpNet`) behind uniform domain contracts.
- **Asynchronous RabbitMQ Workers (`messaging`, `notifications`, `reconciliation`):**
  - `PaymentEventRabbitBridge` listens with `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` so messages are only published after SQL Server commits cleanly.
  - Messages route via topic exchange `paylink.events` into `notifications.queue`, `notifications.retry.queue` (TTL dead-letter backoff), terminal `notifications.dlq`, and `reconciliation.queue`.
- **Architecture Decision Records (`docs/adr/`):**
  - [ADR-001 (`paylink_architecture_report.md`)](adr/paylink_architecture_report.md): C4 context/component overview & broker topology.
  - [ADR-002 (`ADR-002-module-communication.md`)](adr/ADR-002-module-communication.md): Direct in-process ports for ACID paths vs RabbitMQ `AFTER_COMMIT` events for notifications & reconciliation.
  - [ADR-003 (`ADR-003-data-ownership.md`)](adr/ADR-003-data-ownership.md): Single SQL Server instance vs database-per-module; module table ownership rules (`V1`–`V6`).
  - [ADR-004 (`ADR-004-architecture-style-and-quality-analysis.md`)](adr/ADR-004-architecture-style-and-quality-analysis.md): Modular Monolith vs Microservices comparison + 1-page analysis of Performance, Availability, and Modifiability.

---

## 3. Five Design Patterns Catalogue

### Pattern Mapping Table

| # | Pattern | Purpose | Repository Packages / Files |
|---|---|---|---|
| 1 | **State** | Enforces strict 8-state payment transitions | `src/main/java/com/paylink/payment/` (`PaymentStateMachine`, `PaymentState`, `Payment`, `PaymentStatus`) |
| 2 | **Adapter + Factory** | Isolates biller protocols & ElectroCo v2 changes | `src/main/java/com/paylink/integration/` (`BillerPort`, `BillerAdapterFactory`, `ElectroCoAdapter`, `AquaCoAdapter`, `TopUpNetAdapter`) |
| 3 | **Strategy** | Encapsulates fee formulas & top-up rules | `src/main/java/com/paylink/fees/` (`FeeStrategy`, `FixedFeeStrategy`, `PercentageFeeStrategy`, `TieredFeeStrategy`, `FeeCalculator`) and `src/main/java/com/paylink/wallet/` (`TopUpMethodStrategy`) |
| 4 | **Chain of Responsibility** | Ordered fail-fast fraud & limit pipeline | `src/main/java/com/paylink/fraud/` (`FraudCheckChain`, `FraudCheckHandler`, `SinglePaymentLimitHandler`, `AccountStatusCheckHandler`, `DailyLimitCheckHandler`, `PersistentVelocityCheckHandler`) |
| 5 | **Command + Observer (Event-Driven)** | Durable retry commands & post-commit broker events | `src/main/java/com/paylink/integration/` (`UnknownPaymentRetryScheduler`, `PaymentStatusQueryCommand`) & `src/main/java/com/paylink/messaging/` (`PaymentEventRabbitBridge`, `NotificationEventConsumer`) |

---

### 3.1 State Pattern — Payment Lifecycle Integrity

- **Problem:** A payment must strictly progress through 8 states (`INITIATED` → `FUNDS_HELD` → `SENT_TO_BILLER` → `COMPLETED` | `FAILED` | `UNKNOWN`, `UNKNOWN` → `COMPLETED` | `FAILED`, `FAILED` → `REFUNDED`). Ad-hoc `if` statements risk releasing money prematurely from `UNKNOWN` or reversing `COMPLETED` payments without Support approval.
- **Code Before:**
```java
if (payment.getStatus().equals("UNKNOWN") && billerTimeout) {
    payment.setStatus("REFUNDED"); // Dangerous direct skip!
}
```
- **AI Refactoring Prompt & Answer:**  
  *Prompt:* `"Refactor payment state transitions into a Java State Pattern enforcing section 2.5 transitions."`  
  *AI Answer Summary:* Generated an enum state machine, initially adding `REFUNDED` as an outgoing transition from `COMPLETED` (`FR-27` refunds) and auto-refunding `UNKNOWN` after retries.
- **Critique (Wrong / Risky):** Allowing `COMPLETED -> REFUNDED` directly breaks the brief's terminal-state invariant (Section 2.5) and mixes customer-requested refunds (`FR-27`, stored separately in `paylink.refunds`) with biller failure hold releases. Auto-refunding `UNKNOWN` before biller confirmation violates BR-09.
- **Final Code (`src/main/java/com/paylink/payment/PaymentStateMachine.java`):**
```java
private static Map<PaymentStatus, PaymentState> buildStates() {
    final Map<PaymentStatus, PaymentState> map = new EnumMap<>(PaymentStatus.class);
    map.put(PaymentStatus.INITIATED, () -> Set.of(PaymentStatus.FUNDS_HELD, PaymentStatus.REJECTED));
    map.put(PaymentStatus.FUNDS_HELD, () -> Set.of(PaymentStatus.SENT_TO_BILLER));
    map.put(PaymentStatus.SENT_TO_BILLER, () -> Set.of(
            PaymentStatus.COMPLETED, PaymentStatus.FAILED, PaymentStatus.UNKNOWN));
    map.put(PaymentStatus.UNKNOWN, () -> Set.of(PaymentStatus.COMPLETED, PaymentStatus.FAILED));
    map.put(PaymentStatus.FAILED, () -> Set.of(PaymentStatus.REFUNDED));
    map.put(PaymentStatus.COMPLETED, Set::of);
    map.put(PaymentStatus.REJECTED, Set::of);
    map.put(PaymentStatus.REFUNDED, Set::of);
    return map;
}
```

### 3.2 Adapter + Factory Pattern — Biller Integration & ElectroCo v2 Isolation

- **Problem:** Supporting REST JSON (`ElectroCo v2` using piasters and HMAC-SHA256), SOAP/XML (`AquaCo`), and async callbacks (`TopUpNet`) directly inside `PaymentProcessingService` couples core payment logic to wire schemas and breaks NFR-4 modifiability.
- **Code Before:**
```java
if ("ELECTROCO".equals(billerCode)) {
    restClient.post().uri("/pay").body(Map.of("amount", billAmount));
} else if ("AQUACO".equals(billerCode)) {
    soapClient.call(xmlBody);
}
```
- **AI Refactoring Prompt & Answer:**  
  *Prompt:* `"Apply Adapter + Factory for billers and upgrade ElectroCoAdapter to v2 (meter_id, amount_piasters, HMAC-SHA256)."`  
  *AI Answer Summary:* Created `BillerPort` and `BillerAdapterFactory`, but placed `billAmount * 100` piaster logic inside `PaymentProcessingService` and treated unknown response strings as `FAILED`.
- **Critique (Wrong / Risky):** Leaking piasters into core payment orchestration couples domain logic to ElectroCo's wire format, and mapping an unrecognized response string to `FAILED` would wrongly release held money if the biller had actually charged the bill.
- **Final Code (`src/main/java/com/paylink/integration/ElectroCoAdapter.java` & `BillerAdapterFactory.java`):**
```java
final long piasters = request.paymentAmount().movePointRight(2)
        .setScale(0, RoundingMode.UNNECESSARY).longValueExact();
fields.put("payment_ref", request.paymentReference());
fields.put("invoice_ref", request.customerReference());
fields.put("amount_piasters", piasters);
final JsonNode response = sendSigned("/v2/payments", fields);
final String status = response.path("status").asText().toLowerCase(Locale.ROOT);
if (status.equals("paid")) {
    outcome = BillerPaymentResponse.Outcome.SUCCESS;
} else if (status.equals("rejected") || status.equals("failed")) {
    outcome = BillerPaymentResponse.Outcome.FAILED;
} else {
    throw new BillerIntegrationException(BillerIntegrationException.FailureType.UNKNOWN_OUTCOME,
            "ElectroCo returned an unrecognised status: " + status);
}
```

### 3.3 Strategy Pattern — Configurable Fees & Promotions

- **Problem:** Fee pricing varies by service type (Fixed `2.50 EGP` for Electricity/Water, `1.5%` min `1.00 EGP` for Mobile Top-Up, Tiered slabs for Internet, or `0.00 EGP` during active biller promotions) and top-up methods (`SIMULATED_CARD`, `AGENT_CASH`). Conditional branching in services violates Open/Closed Principle.
- **Code Before:**
```java
if (type == MOBILE) {
    return Math.max(1.0, amount * 0.015); // Float rounding errors + hardcoded branch!
}
```
- **AI Refactoring Prompt & Answer:**  
  *Prompt:* `"Refactor fee rules into Strategy pattern using BigDecimal and support active promotions."`  
  *AI Answer Summary:* Introduced `FeeStrategy`, `FixedFeeStrategy`, `PercentageFeeStrategy`, `TieredFeeStrategy`, and `FeeCalculator`; however, initial code compared unscaled multiplication before rounding to 2 decimals.
- **Critique (Unnecessary / Subtle Bug):** Comparing unrounded `BigDecimal` values (`0.996` vs `1.00`) causes off-by-one-piaster rounding discrepancies when serialized to `DECIMAL(19,2)` in SQL Server. Rounding `HALF_UP` to 2 decimal places before applying the `1.00 EGP` minimum ensures deterministic accounting.
- **Final Code (`src/main/java/com/paylink/fees/PercentageFeeStrategy.java` & `FeeCalculator.java`):**
```java
public BigDecimal calculate(final BigDecimal amount, final FeeConfig config) {
    final BigDecimal percentageFee = amount
            .multiply(config.mobilePercentageRate())
            .setScale(2, RoundingMode.HALF_UP);
    final BigDecimal minimumFee = config.mobileMinimumFee().setScale(2, RoundingMode.HALF_UP);
    if (percentageFee.compareTo(minimumFee) < 0) {
        return minimumFee;
    }
    return percentageFee;
}
```

### 3.4 Chain of Responsibility — Ordered Fail-Fast Fraud Pipeline

- **Problem:** Every payment must pass checks in strict order: (1) amount bounds (`5`–`10,000 EGP`), (2) account not blocked, (3) Cairo daily limit (`5,000` Basic / `30,000 EGP` Verified on bill amount), (4) 60-second velocity limit (5 attempts → auto-block 10 minutes). Mixing these inside `PaymentProcessingService` creates a brittle god-method.
- **Code Before:**
```java
if (user.isBlocked()) reject();
if (billAmount > 10000) reject(); // Wrong order + checked UTC day with fees included!
```
- **AI Refactoring Prompt & Answer:**  
  *Prompt:* `"Build a Chain of Responsibility for single-payment bounds, blocked check, Cairo daily limit, and 60s velocity."`  
  *AI Answer Summary:* Built `FraudCheckChain` and handlers, but `DailyLimitCheckHandler` initially summed `total_amount` (bill + fee) using `LocalDate.now(ZoneOffset.UTC)`.
- **Critique (Wrong Business Logic):** Per AMB-01 and AMB-02, daily limits apply strictly to `bill_amount` (excluding fees) across `Africa/Cairo` midnight boundaries (`CairoDay`), and only for `FUNDS_HELD`, `SENT_TO_BILLER`, `UNKNOWN`, and `COMPLETED` payments (never counting `REJECTED`/`FAILED`/`REFUNDED`).
- **Final Code (`src/main/java/com/paylink/fraud/DailyLimitCheckHandler.java` & `FraudCheckChain.java`):**
```java
final DayWindow cairoDay = CairoDay.windowContaining(context.now());
final BigDecimal paidToday = paidAmounts.sumBillAmounts(
        context.accountId(), cairoDay, COUNTED_STATUSES);
final LimitDecision decision = policy.check(
        context.verificationLevel(), context.billAmount(), paidToday);
return decision.allowed()
        ? FraudCheckResult.pass()
        : FraudCheckResult.reject(decision.reason());
```

### 3.5 Command + Observer (Event-Driven) — Durable Retries & RabbitMQ `AFTER_COMMIT`

- **Problem:** Payment outcomes must send SMS/Push notifications and recover `UNKNOWN` payments at `T+1m`, `T+5m`, and `T+15m`. Blocking HTTP threads on notification gateways violates Hard Case #5 (notification outages must not fail or delay payments) and single-thread timers lose work across restarts.
- **Code Before:**
```java
@Transactional
public PaymentResult pay(...) {
    paymentRepo.save(completed);
    smsGateway.sendReceipt(...); // Pre-commit + blocks caller thread if SMS gateway is down!
}
```
- **AI Refactoring Prompt & Answer:**  
  *Prompt:* `"Decouple notification dispatch with @TransactionalEventListener(AFTER_COMMIT) + RabbitMQ TTL DLQ retries and persist Unknown re-query commands."`  
  *AI Answer Summary:* Initial draft published to `RabbitTemplate` inside `@Transactional` and retried SMS failures with `Thread.sleep(...)`.
- **Critique (Risky):** Pre-commit broker publishing leaks false receipts if SQL Server rolls back on commit (e.g., optimistic lock conflict). `Thread.sleep` inside `@RabbitListener` starves consumer threads. Using `AFTER_COMMIT`, RabbitMQ TTL dead-letter queue (`notifications.retry.queue`), and DB-leased `requery_tasks` eliminates both risks.
- **Final Code (`src/main/java/com/paylink/messaging/PaymentEventRabbitBridge.java`):**
```java
@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
public void onPaymentCompleted(final PaymentCompletedEvent event) {
    final String billerCode = resolveBillerCode(event.paymentId());
    for (final String channel : configuredChannels("PAYMENT_COMPLETED")) {
        send(new NotificationEventPayload(event.paymentId(), event.paymentReference(),
                event.customerId(), billerCode, event.billAmount(), event.feeAmount(),
                event.totalAmount(), "PAYMENT_COMPLETED", channel, null, 1),
             RabbitMqTopologyConfig.RK_PAYMENT_COMPLETED);
    }
}
```

---

## 4. ElectroCo API v2 Change Request Proof

Per Section 2.4, ElectroCo upgraded endpoints and contracts (`/v2/inquiries`, `/v2/payments`, `/v2/payment-status`) requiring `meter_id`, `invoice_ref`, integer `amount_piasters`, `payment_ref`, and HMAC-SHA256 signature header `X-PayLink-Signature`.

- **Only these files changed for ElectroCo v2:**
  1. `src/main/java/com/paylink/integration/ElectroCoAdapter.java`
  2. `src/main/java/com/paylink/integration/BillerIntegrationConfiguration.java`
  3. `compose.yaml` & `.env.example` (`ELECTROCO_SIGNING_SECRET`)
- **Modules completely untouched (`0` edits):** `accounts`, `wallet`, `catalog`, `fees`, `fraud`, `payment`, `notifications`, `reconciliation`, `refunds`.
- **Automated Extensibility Proof:** `ExtensibilityPendingTest#tc105_addANewBillerWithoutChanging` dynamically registers a brand-new `NEWCO` adapter and fee/catalog configuration at runtime and executes end-to-end inquiry + payment + ledger capture with zero code changes to any existing business module.

---

## 5. Automated Testing, Hard Cases 1–8 & Coverage Results

- **Checkstyle (`mvn --batch-mode clean checkstyle:check`):** **0 violations** across all production and test sources.
- **Unit & Functional Suite (`mvn --batch-mode clean checkstyle:check verify`):** **293 tests run, 0 failures, 0 errors, 0 skipped** (including all 54 previously `@Disabled` acceptance tests in `src/test/java/com/paylink/pending/`).
- **JaCoCo Domain-Logic Line Coverage Gate (`>= 70%`):** **72.16% (`1,804 / 2,500` lines covered across `120` domain classes)** — enforced automatically by `jacoco:check` and printed in CI summary.
- **Live SQL Server + RabbitMQ + Docker Mocks IT (`scripts/test-sqlserver-docker.ps1`):** `PayLinkSqlServerPaymentIT` — **13 tests run, 0 failures, 0 errors, 0 skipped**.
- **Load Test (`scripts/load_test.py`):** 10-second mixed-biller Compose run (`300` accounts, `300` workers, `1,000` attempts against live SQL Server with `READ_COMMITTED_SNAPSHOT ON` + RabbitMQ + mock billers) completed `994 / 1,000` payments (`6` transient errors) at **28.93 TPS** (`p50 = 7,492.19 ms`), bounded locally by AquaCo's simulated 3s inquiry + 3s payment delay on 30% of traffic.

### All 8 Hard Cases Automated Test Mapping (Section 2.7)

| Hard Case | Scenario | Automated Test Method |
|---|---|---|
| **HC-1** | Duplicate `Idempotency-Key` sequential & concurrent race | `IdempotencyPendingTest#tc75_samePaymentSentTwiceWithThe` & `tc80_twoSimultaneousRequestsWithTheSame` |
| **HC-2** | Biller timeout moves payment to `UNKNOWN` and keeps funds held | `BillerOutcomesPendingTest#tc63_electrocoAnswersAfter12Seconds` |
| **HC-3** | Biller refusal moves to `FAILED -> REFUNDED`, releases hold, notifies reason | `BillerOutcomesPendingTest#tc62_aquacoRefusesThePayment` & `NotificationsPendingTest#tc89_notificationOnFailure` |
| **HC-4** | Concurrent wallet payments covering only 1 payment succeed once, never negative | `WalletLedgerPendingTest#hc4_twoSimultaneousPaymentsForSameWalletOnlyOneSucceeds` |
| **HC-5** | SMS provider outage keeps payment `COMPLETED`, retries 3 times, marks `UNDELIVERED` | `NotificationsPendingTest#tc90_smsProviderDownAtCompletion` |
| **HC-6** | Duplicate `TopUpNet` callback settles once and ignores duplicate | `BillerOutcomesPendingTest#tc71_topupnetSendsTheSuccessCallbackTwice` |
| **HC-7** | Reconciliation CSV discrepancy (`PAID` vs PayLink `FAILED`) flagged without mutating state | `ReconciliationPendingTest#tc97_settlementListsAPaymentPaylinkHas` |
| **HC-8** | New biller (`NewCo`) & ElectroCo v2 isolation without modifying core modules | `ExtensibilityPendingTest#tc105_addANewBillerWithoutChanging` |

---

## 6. CI/CD Pipeline, Health Check & Rollback

1. **Every Push / PR ([`.github/workflows/ci.yml`](../.github/workflows/ci.yml)):**
   - Runs `mvn --batch-mode checkstyle:check` (fails on any lint violation).
   - Runs `mvn --batch-mode --no-transfer-progress clean verify` (executes all 293 tests and enforces JaCoCo >= 70% domain-logic coverage gate).
   - Reports exact domain-logic coverage % in CI logs and `$GITHUB_STEP_SUMMARY`, uploads JaCoCo HTML report artifact, and builds Docker images (`paylink-app` and `paylink-mocks`).
2. **Main Branch Local Deployment (`deploy-local` job on `self-hosted` runner):**
   - Executes `scripts/deploy-local.ps1` (preserves prior image tag `paylink-app:previous`, builds/starts full Docker Compose stack, polls `http://localhost:8080/actuator/health` for `status: UP`).
   - If the health check fails or times out, CI triggers `scripts/rollback.ps1`, re-tagging `paylink-app:previous` to `latest` and restarting `app`.

---

## 7. Deployment Comparison (Local vs. Two Cloud Options)

| Dimension | Option 1 (Chosen): Local Docker Compose (`compose.yaml`) | Option 2: Single Cloud VM (AWS EC2 / Azure B-Series VM) | Option 3: Managed Containers (AWS ECS Fargate / Azure Container Apps + RDS) |
|---|---|---|---|
| **Estimated Monthly Cost** | **\$0/month** — runs completely on team laptop / university lab hardware with zero cloud bill. | **~\$65–\$115/month** — single 4 vCPU / 8 GB RAM Linux VM running Docker Compose + EBS volume + Elastic IP. | **~\$180–\$320/month** — Managed SQL Server RDS (`db.t3.medium`+) + Amazon MQ (RabbitMQ) + 2x Fargate app tasks + ALB. |
| **Scalability & Throughput** | Vertical scaling capped by laptop CPU/RAM; multi-instance test possible locally (`--scale app=2`, supported by DB leases on `requery_tasks`), but single-host I/O bottlenecks mock/DB load tests. | Manual vertical VM resize or manual horizontal cloning behind Nginx; still constrained by single SQL Server instance on the same VM disk/memory. | Independent horizontal autoscaling of `app` tasks and RabbitMQ consumers triggered by CPU or `notifications.queue` depth; scales seamlessly past 100+ TPS without port/disk contention. |
| **Availability & Operational Risk** | **High host dependency:** laptop sleep, host reboot, or Wi-Fi drop stops the portal; single point of failure with manual local Docker volume backups only. | **Moderate risk:** static public endpoint, but OS patching, TLS renewal, disk monitoring, and single-VM hardware failure remain manual team responsibilities. | **Low operational risk:** managed Multi-AZ database failovers, automated encrypted backups, rolling zero-downtime blue/green deployments, and managed secrets/IAM isolation. |
| **Fit for PayLink** | Optimal for this coursework deliverable, reproducible offline evaluation, deterministic mock testing, and zero-cost local CI/CD deployment. | Best next step for a low-budget student staging server requiring a shared public URL. | Required choice for production Egyptian utility payments with regulatory audit SLAs and sustained high concurrency. |

---

## 8. AI Lessons Learned (Prompt Log Metrics)

- **Logged Entries ([`docs/prompt-log.md`](prompt-log.md)):** **33 total entries** (**P1–P25** in Phase 1 + **8 Phase 2 engineering entries**).
- **Where AI Helped:** Accelerated UML/ERD refinement, Spring Data JPA entities, Flyway `V1`–`V6` SQL scripts, parameterized JUnit 5/MockMvc test harnesses, RabbitMQ topology boilerplate, and building the multi-role HTML/CSS/JS Web Portal (~3x faster initial implementation).
- **Where AI Failed & Human Verification Fixed It (7 Rejected / Fixed AI Suggestions in Phase 2):**
  1. Proposed storing a mutable cached `balance` column instead of immutable `ledger_entries` SUM (`Rejected` — violated BR-16).
  2. Allowed direct `COMPLETED -> REFUNDED` transition & auto-refunded `UNKNOWN` timeouts (`Rejected & Fixed` — violated Section 2.5).
  3. Leaked `ElectroCo v2` piasters calculation into core `PaymentProcessingService` (`Fixed` — preserved NFR-4 boundary).
  4. Computed daily fraud limits in UTC including fees (`Fixed` — switched to `CairoDay` on `bill_amount`).
  5. Published RabbitMQ messages pre-commit inside `@Transactional` and retried via `Thread.sleep` (`Rejected & Fixed` — switched to `AFTER_COMMIT` + TTL DLQ).
  6. Trusted `X-User-Id`/`X-User-Role` client headers instead of signed JWTs (`Rejected` — security vulnerability).
  7. Used client-side-only phone check and left SQL Server without `READ_COMMITTED_SNAPSHOT ON` (`Fixed` — added server-side `@Pattern("^01\\d{9}$")` + snapshot isolation, eliminating top-up deadlocks).
