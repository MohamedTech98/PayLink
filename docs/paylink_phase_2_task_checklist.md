# PayLink — Phase 2 Module Breakdown & Implementation Checklist

This checklist breaks the PayLink Phase 2 system into modular workstreams aligned with the Student Brief, 18-table ERD, 5 required design patterns, 8 hard cases, and CI/CD deliverables. Use it to assign tasks across the team and track progress toward the `final` release tag.

---

## 0. Shared Foundation & Database (`com.paylink.shared`)
*Complete first (or in parallel on Day 1) so all other modules build against a consistent schema and configuration.*

- [ ] **Flyway Schema Migration (`V2__create_core_tables.sql`):** Create all 18 tables in the `paylink` schema using SQL Server T-SQL types (`UNIQUEIDENTIFIER`, `DECIMAL(12,2)`, `DATETIME2`), including `UNIQUE(customer_id, idempotency_key)` on `payments`, `CHECK(total_amount = bill_amount + fee_amount)`, and optimistic locking `version` on `wallets`.
- [ ] **Externalized Business Rules Config:** Move all fixed rules (limits, fees, 40% commission, velocity 5/60s, 10s biller timeout, 1/5/15m retries, 3 notification retries) into `application.yml` and DB-backed configuration (FR-24).
- [ ] **OpenAPI / Swagger Documentation:** Add `springdoc-openapi` so all 20+ REST endpoints are auto-documented and testable via Swagger UI.
- [ ] **Auth & Role Guard:** Implement authentication and role-based access control for `Customer`, `Agent`, `Admin`, and `SupportEmployee`.
- [ ] **Audit Log Service (FR-25):** Create an append-only `AuditLogService` that writes 1:1 audit entries for every financial `LedgerEntry` (in the same DB transaction) and every admin/support action.
- [ ] **Global Error Handling & Checkstyle:** Add `@RestControllerAdvice` for consistent error responses and ensure `mvn validate` (`checkstyle.xml`) stays green.

---

## 1. Accounts & Wallet (`com.paylink.accounts`)
- [ ] **Customer Registration & Profile (FR-1):** Register customers with default `Basic` verification level and automatically provision an EGP `Wallet`.
- [ ] **Verification Upgrade (FR-2):** Endpoint/service to upgrade a customer from `Basic` (5,000 EGP/day) to `Verified` (30,000 EGP/day).
- [ ] **Immutable Ledger & Derived Balances (FR-3, FR-5):** Implement `LedgerEntry` writes (`HOLD_PLACE`, `HOLD_CAPTURE`, `HOLD_RELEASE`, `TOPUP_CREDIT`, `COMMISSION_CREDIT`) and compute `availableBalance` and `heldBalance` strictly via DB sum queries—never overwrite a balance column directly.
- [ ] **Wallet Top-Up (FR-4):** Support `SimulatedCard` and `AgentCash` top-ups (`wallet_topups`), crediting the customer's `Available` bucket.
- [ ] **Hold Management & Concurrency Safety (FR-12, Hard Case #4):** Implement `placeHold`, `captureHold`, and `releaseHold` using optimistic locking (`wallets.version`) and transaction isolation so two concurrent payments never produce a negative balance.
- [ ] **Account Blocking (FR-21):** Support endpoints to block and unblock user accounts (`account_status`, `blocked_until`) with mandatory audit logging.
- [ ] **Module Tests:** Unit and integration tests for `BigDecimal` ledger math, top-ups, and multi-threaded concurrent spending (Hard Case #4).

---

## 2. Biller Catalog (`com.paylink.catalog`)
- [ ] **Admin Biller & Service Management (FR-6):** CRUD endpoints for Admins to add, edit, enable, and disable billers and their services.
- [ ] **Customer Catalog Discovery (FR-7):** Public/customer endpoints to list active billers, services, min/max amounts, and required input field schemas (`required_input_fields` JSON).
- [ ] **Runtime Config Updates (FR-24):** Admin endpoints to update fee policies, fee tiers, promotions, and daily/single limits without redeploying.
- [ ] **Seed Data Migration (`V3__seed_billers_and_fees.sql`):** Pre-populate `ElectroCo`, `AquaCo`, `TopUpNet` (and optional `NetCo`) with their default fee policies and input schemas.
- [ ] **Module Tests:** Unit and MockMvc tests for catalog filtering, disabled biller rejection, and admin config updates.

---

## 3. Fees & Commissions (`com.paylink.fees`)
- [ ] **Fee Calculation — Strategy Pattern (FR-16):** Implement `FeeCalculationStrategy` with concrete strategies:
  - `FixedFeeStrategy` (Electricity & Water: 2.50 EGP).
  - `PercentageFeeStrategy` (Mobile top-up: 1.5%, minimum 1.00 EGP).
  - `TieredFeeStrategy` (Internet: 2.00 EGP up to 200 EGP; 4.00 EGP above).
- [ ] **Promotion Override (FR-16):** Check `promotions` for an active window (`start_at` to `end_at`) matching the biller and override `feeAmount` to `0.00` EGP.
- [ ] **Agent Commission Service (FR-17):** Calculate 40% of the final `feeAmount` on agent-assisted payments, record in `commissions`, and credit the Agent's wallet `Available` balance upon payment completion.
- [ ] **Module Tests:** Unit tests covering all 3 fee strategies, exact `BigDecimal` rounding, active vs. expired promotions, and 40% agent commission.

---

## 4. Fraud Checks (`com.paylink.fraud`)
- [ ] **Fraud Pipeline — Chain of Responsibility Pattern:** Implement `FraudCheckHandler` chain executed before placing a hold:
  1. `AccountStatusCheckHandler`: Reject if account is `Blocked` or `blocked_until` is in the future.
  2. `SinglePaymentLimitHandler` (FR-18): Reject if amount is outside global bounds (5–10,000 EGP) or service-specific bounds.
  3. `DailyLimitCheckHandler` (FR-18): Sum today's completed/pending payments and reject if exceeding 5,000 EGP (`Basic`) or 30,000 EGP (`Verified`).
  4. `VelocityCheckHandler` (FR-19): If >5 payments occur in 60 seconds, reject the payment and automatically block the account for 10 minutes.
- [ ] **Module Tests:** Unit tests for each handler individually and full chain short-circuiting with clear rejection reasons.

---

## 5. Biller Integration & Mock Billers (`com.paylink.integration`)
- [ ] **Adapter & Factory Patterns (FR-15, Hard Case #8):** Define a common `BillerPort` interface (`inquire`, `pay`, `queryStatus`) and `BillerAdapterFactory` resolving adapters by `biller_code` / configuration so adding a biller touches only this module.
- [ ] **ElectroCo Adapter (v1 -> v2 Change Request):** Implement REST/JSON adapter (<1s). Then apply the **Phase 2 Change Request**: switch to v2 renamed fields, convert EGP to piasters, and sign every request—touching **only** the ElectroCo adapter and config.
- [ ] **AquaCo Adapter (Hard Case #3):** Implement SOAP-style XML over HTTP adapter (2–4s latency), mapping XML error codes and rejecting payments above the bill amount.
- [ ] **TopUpNet Adapter (FR-14):** Implement asynchronous REST/JSON adapter handling `"accepted"` responses while leaving payment in `SentToBiller` until callback arrival.
- [ ] **NetCo Batch Adapter (Optional):** Daily CSV export/import for internet bills.
- [ ] **Timeout & Retry Scheduler — Command Pattern (FR-13, Hard Case #2):** Enforce a 10-second timeout on live billers (transitioning to `Unknown`) and schedule re-queries at **1, 5, and 15 minutes** (max 3 attempts) before handing off to reconciliation.
- [ ] **Mock Biller Containers (`compose.yaml`):** Build lightweight mock servers for ElectroCo, AquaCo, and TopUpNet with fault-injection flags (normal, 12s timeout, error rejection, duplicate callback) and wire them into `compose.yaml`.
- [ ] **Module Tests:** Adapter unit tests (WireMock/MockServer), timeout test (Hard Case #2), AquaCo rejection test (Hard Case #3), and ElectroCo v2 signing/piasters test.

---

## 6. Payment Processing (`com.paylink.payment`)
- [ ] **Payment Lifecycle — State Pattern (FR-11):** Enforce exact transitions (`Initiated -> FundsHeld | Rejected`, `FundsHeld -> SentToBiller`, `SentToBiller -> Completed | Failed | Unknown`, `Unknown -> Completed | Failed`, `Failed -> Refunded`). Block illegal transitions (e.g., never auto-refund `Unknown`; `Completed`, `Rejected`, and `Refunded` are final).
- [ ] **Bill Inquiry Endpoint (FR-8):** Query the biller via `BillerPort`, compute fee + total via `Fees`, persist `bill_inquiries`, and return the quote.
- [ ] **Pay Bill Orchestrator (FR-9, FR-12):** Coordinate the end-to-end flow: Idempotency check -> Fraud Chain -> Fee Calculation -> Place Hold -> Call Biller -> Capture Hold & Credit Commission (on `Completed`) OR Release Hold (on `Failed`) -> Publish Domain Event.
- [ ] **Idempotency Guard (FR-10, Hard Case #1):** Enforce `UNIQUE(customer_id, idempotency_key)` and return the original payment result on duplicate submissions without double-charging.
- [ ] **Async Callback Endpoint (FR-14, Hard Case #6):** Expose webhook endpoint for TopUpNet callbacks; complete or fail the payment once, and ignore + log duplicate callbacks.
- [ ] **Support Search & History (FR-20):** Search payment by `payment_reference` and return full state/audit history.
- [ ] **Post-Completion Refund Request (FR-27 — *Could*):** Customer submits refund request on a `Completed` payment; Support approves/rejects in `refunds`.
- [ ] **Admin Daily Totals Report (FR-28 — *Could*):** Aggregate daily payments, fees earned, commissions paid, and failures per biller.
- [ ] **Module Tests:** State machine transition tests, duplicate request test (Hard Case #1), duplicate callback test (Hard Case #6), and full end-to-end payment API tests.

---

## 7. Notifications & RabbitMQ Worker (`com.paylink.notifications`)
- [ ] **RabbitMQ Infrastructure:** Add `rabbitmq:3-management` to `compose.yaml` and `spring-boot-starter-amqp` to `pom.xml`. Configure Topic Exchange, `Notification Queue`, and `Retry / Dead-Letter Queue (DLQ)` with TTL.
- [ ] **Event Publisher (Observer / Event-Driven):** Publish `PaymentCompleted` and `PaymentFailed` domain events from `Payment Processing` to RabbitMQ after DB commit.
- [ ] **Notification Worker (FR-22, FR-23, Hard Case #5):** Consume messages from `Notification Queue`, render SMS/Email/Push templates, and dispatch to mock providers:
  - If provider is **available**: deliver, `ACK` message, save status `Sent`.
  - If provider is **down**: `NACK (requeue=false)` to Retry/DLQ to resend later; after **3 failed attempts**, mark `Undelivered` in `notifications` without affecting the payment.
- [ ] **Module Tests:** Test SMS outage resilience (Hard Case #5) verifying payment still completes and notification retries 3 times before becoming `Undelivered`.

---

## 8. Reconciliation (`com.paylink.reconciliation`)
- [ ] **Settlement Ingestion & Parser (FR-26):** Accept/parse nightly biller settlement files (`settlement_files`) and match records by `payment_reference`.
- [ ] **Discrepancy Detection (Hard Case #7):** Compare settlement records against `payments`:
  - Resolve `Unknown` payments (`Completed` if in settlement, `Failed` + release hold if missing).
  - Flag mismatches (e.g., settlement lists a payment PayLink marked `Failed`) in `reconciliation_differences`.
- [ ] **Support Review Endpoint:** Allow Support to view daily reconciliation reports and mark differences as `reviewed`.
- [ ] **Module Tests:** Automated test for Hard Case #7 (settled payment marked `Failed` locally is flagged in the report).

---

## 9. DevOps, Testing & Phase 2 Submission Deliverables
- [ ] **TDD Git Evidence:** Ensure at least **3 features** have clean commit history showing: (1) failing test commit -> (2) passing implementation commit -> (3) refactor commit.
- [ ] **Coverage & Hard Cases:** Configure JaCoCo in `pom.xml` and GitHub Actions to enforce **>70% line coverage** on domain logic and verify all **8 Hard-Case tests** pass.
- [ ] **Performance Test (NFR-2):** Run a load test (k6 / JMeter / Gatling) sustaining **100 payments/sec for 1 minute** against mock billers and capture metrics.
- [ ] **CI/CD & Local Deploy:** Update `.github/workflows/ci.yml` to build, Checkstyle lint, run tests, report coverage, build Docker images, and deploy locally on `main` with `/actuator/health` verification + documented rollback step.
- [ ] **Minimal Client UI / CLI:** Build a simple web page or CLI script to demonstrate bill inquiry, payment, and refund for the demo video.
- [ ] **Documentation Pack:**
  - 3+ ADRs in `/docs/adr/` (`ADR-001` done; add `ADR-002` Communication & `ADR-003` Data Ownership) + 1-page quality analysis.
  - 1-page Deployment Comparison (Local Docker vs. Cloud VM vs. Managed Containers).
  - 5 Design Pattern write-ups (problem, before code, AI prompt/answer, critique, final code, folder mapping table).
  - ElectroCo v2 changed-files isolation proof.
  - `/docs/prompt-log.md` updated with 5+ new entries and 5+ rejected/fixed AI suggestions.
  - `README.md` runnable in 2 commands, Final Report PDF (max 15 pages), 8-minute Demo Video, and `final` Git tag.

---

## Suggested 4-Member Team Split

| Member | Primary Modules & Ownership | Key Hard Cases & Patterns |
| :--- | :--- | :--- |
| **Member 1** | **Shared Foundation + Accounts & Wallet** (Flyway V2, Ledger, Holds, Top-Ups, Audit Log, Auth) | Hard Case #4 (Concurrency / Locking) |
| **Member 2** | **Payment Processing + Fraud Checks** (State Machine, Orchestrator, Idempotency, Callbacks, Support Search) | State Pattern, Chain of Responsibility, Hard Cases #1 & #6 |
| **Member 3** | **Biller Catalog + Fees & Commissions + Biller Integration** (Adapters, Mock Billers, Retries, ElectroCo v2) | Strategy, Adapter, Factory, Command, Hard Cases #2, #3 & #8 |
| **Member 4** | **Notifications (RabbitMQ Worker) + Reconciliation + DevOps/CI** (DLQ, Settlement Report, JaCoCo, Load Test, Deploy/Rollback) | Observer / Event-Driven, Hard Cases #5 & #7 |