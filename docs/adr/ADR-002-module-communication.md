# ADR-002: Module Communication — Direct Interfaces vs. Broker-Backed Events

- **Status:** Accepted (Phase 2)
- **Date:** 2026-12-18
- **Decision Owners:** PayLink Engineering Team (Architecture Lead)

## Context
PayLink separates core financial transactions (`Payment Processing`, `Accounts & Wallet`, `Fraud Checks`, `Fees & Commissions`) from downstream side-effects (`Notifications`, `Reconciliation`, `Agent Commission`). We must decide how modules communicate both synchronously within the core and asynchronously to side-effect handlers without risking partial commits or provider-outage cascading failures.

## Options Considered

### Option A: Pure Synchronous Direct Calls Everywhere
Payment orchestration invokes `WalletService`, `FraudCheckChain`, `BillerPort`, `NotificationProviderPort`, and `Reconciliation` sequentially inside one HTTP request.
- **Pros:** Zero broker infrastructure; easy to trace in one stack trace.
- **Cons:** Slow SMS/Email/Push I/O and 3-retry backoffs block HTTP payment threads and break the 100 TPS NFR-2 target; an SMS outage delays or fails the customer response (violating Hard Case #5); no durable recovery on container restart.

### Option B: Pure Choreography over Message Broker for All Modules
Every step (`CheckFraud`, `PlaceHold`, `CallBiller`, `CaptureHold`) communicates via RabbitMQ topics.
- **Pros:** Maximum decoupling between services.
- **Cons:** Turns simple atomic single-DB balance invariants into distributed Sagas with high latency, eventual-consistency windows where a wallet could appear positive momentarily, and heavy operational complexity.

### Option C (Chosen): Hybrid — Direct Port Interfaces Inside Core + Transactional `AFTER_COMMIT` RabbitMQ Events for Side Effects
Core ACID invariants (`WalletHoldPort`, `FraudCheckChain`, `FeeCalculator`, `AgentCommissionService`) execute synchronously via explicit Java port interfaces inside short SQL Server transactions (with external biller HTTP calls kept outside DB locks). Downstream side effects (`PaymentCompletedEvent`, `PaymentFailedEvent`, `RefundDecisionEvent`, and asynchronous reconciliation requests) are bridged via `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` onto **RabbitMQ** (`paylink.events` topic exchange, `notifications.queue`, `notifications.retry.queue` with TTL dead-lettering, `notifications.dlq`, and `reconciliation.queue`).

## Decision
Adopt **Option C**.

## Trade-offs & Consequences
- **Financial correctness:** Wallet holds, captures, releases, ledger rows, and payment state transitions commit atomically in SQL Server.
- **Zero premature notifications:** `@TransactionalEventListener(phase = AFTER_COMMIT)` guarantees RabbitMQ never publishes a receipt for a payment whose DB transaction rolled back.
- **Resilience (Hard Case #5):** If the SMS/Push provider is down, `NotificationEventConsumer` routes the payload through `notifications.retry.queue` (TTL DLX back to `notifications.queue`) up to `notification.max_retries` (3 retries / 4 total attempts) before marking the notification `UNDELIVERED` and parking it in `notifications.dlq`—leaving the completed payment untouched.
- **Operational cost:** Adds one `rabbitmq:3-management` container to `compose.yaml` and requires idempotent consumers (enforced by unique index `uq_notifications_payment_event_channel`).
