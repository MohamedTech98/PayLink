# Member 2 – Payment Processing implementation handoff

This document records the Payment Processing work added to this project snapshot and the integration work that remains with Members 1 and 4. The implementation deliberately does not replace their account, wallet, persistence, audit, or RabbitMQ modules.

## Implemented in this branch

### Payment Processing (`com.paylink.payment`)

- `Payment` aggregate validates EGP amount invariants and records every legal state transition with its reason and timestamp.
- `PaymentStateMachine` remains the single authority for allowed transitions.
- `BillInquiryService` calls Member 3's `BillerPort`, calculates the quote with `FeeCalculator`, validates EGP values and mobile top-up amounts, persists a `PaymentInquiry` through a port, and records the biller inquiry exchange.
- `PaymentProcessingService` coordinates idempotency, stored quote ownership, active catalog checks, fee revalidation (`QUOTE_CHANGED`), trusted account loading, fraud chain, hold, biller request, response mapping, and original response persistence.
- Idempotency uses a SHA-256 fingerprint and a 24-hour expiry passed to `PaymentRepository`. A repository implementation must atomically create the payment and idempotency record and enforce the unique customer/key rule.
- Biller `SUCCESS`, `FAILED`, `ACCEPTED`, timeout, transport error and unknown outcomes have separate handling. Unknown outcomes retain the hold.
- TopUpNet callback processing authenticates using `X-PayLink-Callback-Token`, logs unknown references, invalid callbacks, duplicates, conflicts and late callbacks, and only applies a callback while the payment is still `SENT_TO_BILLER` and before its callback deadline.
- Unknown payments use Member 3's status-query scheduler at elapsed T+1, T+5 and T+15 minutes. Three inconclusive attempts mark the payment as waiting for reconciliation; the hold is not released.
- Support search returns payment details and a merged chronological timeline of state changes, ledger entries, biller exchanges, callbacks, re-query attempts and notification attempts.
- Payment API routes are defined under `/api`: `POST /payments/inquiries`, `POST /payments`, `POST /payments/callbacks/topupnet`, and `GET /support/payments/{paymentReference}`.
- The API requires the authenticated actor adapter. Customer/agent ownership and support-role checks are enforced at the controller boundary.

### Fraud checks

- The configured chain order is amount range → blocked account → Cairo-day daily limit → persistent 60-second velocity check.
- The payment is registered before the velocity query so the current attempt is included. The persistence query must exclude only attempts rejected with `ACCOUNT_BLOCKED`.
- The sixth attempt in the configured 60-second window is rejected and asks the Account module to block the account for 10 minutes.

### Permitted Member 3 integration changes

- TopUpNet inquiry forwards the customer-selected mobile top-up amount to the provider and verifies it is positive with at most two decimal places.
- The retry scheduler stops remaining status queries once a definitive success/failure is received.
- Fee configuration supports one configured, inclusive-date promotion for a selected biller and conditionally creates agent commission processing only when the required Member 1 ports exist.
- Mock biller response writing correctly encodes XML/string payloads as bytes; the TopUpNet mock supports callback token, callback outcome/delay, duplicate callback mode and configurable status-query outcome.

## Contracts Member 1 must implement

These are intentional ports, not missing replacement classes. Until the corresponding adapters exist, the payment flow remains disabled by conditional configuration.

1. `PaymentRepository`
   - `createIdempotently(Payment, requestHash, expiresAt)` must atomically insert the payment and idempotency record, and resolve concurrent key collisions to `CREATED`, `REPLAY` or `CONFLICT`.
   - `findIdempotent(customerId, key, requestHash, now)` must enforce the 24-hour retention and distinguish same-body replay from different-body conflict.
   - `storeIdempotentResponse(paymentId, originalResponse)` must preserve the first response.
   - `findByReferenceForUpdate`, `findByIdForUpdate`, `save`, `sumBillAmounts` and `countRecentAttempts` must implement the locking and query contracts documented on the interface.
   - `save` must persist payment changes and all newly appended state-history entries in the same transaction.
2. `PaymentInquiryRepository` – persist successful inquiries and retrieve an inquiry only for the authenticated customer.
3. `PaymentHistoryRepository` – persist biller exchanges, callback logs and re-query attempts; `loadHistory` must include the wallet ledger by payment ID, the inquiry exchange by inquiry ID, and Member 4 notification attempts with their persisted timestamps.
4. `WalletHoldPort` – implement idempotent `placeHold`, `captureHold` and `releaseHold` using the persistent wallet/hold/ledger model. Each operation must join the payment database transaction, use wallet optimistic locking, and write corresponding audit records atomically.
5. `PaymentExecutionContextProvider` – load trusted verification level, account block state and `blockedUntil`; these values must never be accepted from the request body.
6. `PaymentActorProvider` – expose the authenticated customer/agent/support/admin identity and role.
7. `AccountBlocker` – update the temporary account block and write the required system audit record in the same transaction.
8. `CommissionStore` and `AgentWalletCreditPort` – provide idempotent commission recording and agent wallet ledger credit. Agent payments are deliberately rejected with HTTP 503 before creating a payment or placing a hold when this integration is unavailable.

The current `Wallet.hold`, `Wallet.capture` and `Wallet.release` methods in the starter source still throw `UnsupportedOperationException`; they are not used by Payment Processing. Do not connect them directly. Implement the `WalletHoldPort` adapter over Member 1's final wallet service instead.

## Contracts Member 4 must implement

- Add the RabbitMQ dependency, exchange/queue/DLQ and runtime configuration.
- Add a listener for `PaymentCompletedEvent` and `PaymentFailedEvent` using `@TransactionalEventListener(phase = AFTER_COMMIT)` (or an equivalent transactional outbox) so no notification is published before the payment transaction commits.
- Persist notification attempt history so Member 1's `PaymentHistoryRepository.loadHistory` implementation can populate `PaymentNotificationAttemptView`.
- Keep notification failures isolated from the payment transaction.

Payment Processing publishes the two event records through Spring's `ApplicationEventPublisher` inside the transaction. That is an in-process domain event only; it does not publish to RabbitMQ until Member 4 adds the after-commit listener.

## Required shared database decisions

Before implementing the Member 1 adapters, settle the existing ERD/requirements conflicts:

- `Requirements.md` AMB-07 calls for a separate `idempotency_keys` table with `customer_id`, `key`, request hash, payment ID, stored response and creation/expiry information. The Phase 1 ERD instead puts `idempotency_key` in `payments`.
- The `payments` model needs `failure_reason`, `biller_error_code`, `callback_deadline`, and `waiting_for_reconciliation` (or equivalent persisted fields) to support the stated requirements.
- Required persistence includes `bill_inquiries`, `payment_state_history`, biller exchange history, callback logs and `requery_tasks` (or a durable equivalent).
- Payment state plus wallet ledger/hold/audit changes must commit atomically. The biller HTTP request itself must remain outside the database lock/transaction.

The only migration currently present in this repository snapshot is V1, which creates the `paylink` schema but not the application tables. No replacement migration has been added here.

## Remaining limitations / work not claimed as complete

- There are no Member 1 persistence, wallet, authenticated-account or audit adapters in this snapshot. Therefore the Payment Processing endpoints are intentionally conditional and are not yet an executable end-to-end payment flow.
- There is no Member 4 RabbitMQ publisher/worker in this snapshot. Events are raised locally for Member 4 to bridge after commit.
- `UnknownPaymentRetryScheduler` and the TopUpNet callback-deadline timer are currently in-memory. Member 3/Member 1 must persist `requery_tasks` and make accepted-payment deadline recovery restart-safe; a process restart currently loses scheduled jobs even though the payment deadline is stored on the aggregate contract.
- FR-27 post-completion refund requests and FR-28 admin daily totals are marked **Could** in Requirements.md and are not included in this Member 2 implementation.
- NetCo batch integration is optional and is not required for the three live billers.

## Build/test status

Focused JUnit tests were added for the payment aggregate, idempotent replay/conflict behavior, late callbacks after `UNKNOWN`, and persistent velocity blocking. The Python mock was syntax-checked. A Maven build and JUnit run could not be executed in this environment because neither Maven nor a Maven wrapper is present. Docker/Compose runtime validation was also unavailable.
