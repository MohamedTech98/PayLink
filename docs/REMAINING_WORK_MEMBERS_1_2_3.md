# Remaining work for Members 1, 2 and 3

This handoff reflects the current code in this project. It distinguishes implemented code from work that still needs an external contract, authentication, or a real SQL Server run.

## Member 1 — Accounts, Wallet and shared database

### Already present

- Account registration and verification service.
- Account block/unblock operations used by the fraud adapter.
- Wallet top-up, hold, capture and release operations.
- Ledger-backed wallet balances and optimistic-locking repository support.
- V1/V2 schema and shared configuration/audit services.

### Still required

1. Implement real authentication: password hashing/verification, login, JWT/session issuance, expiry and role mapping.
2. Ensure the authenticated principal name is the user's UUID and maps to `CUSTOMER`, `AGENT`, `SUPPORT` or `ADMIN`. Payment and admin APIs intentionally fail closed until this exists.
3. Run SQL Server tests for concurrent wallet updates, optimistic-lock conflicts, transaction rollback and ledger consistency. Unit tests using mocks do not prove SQL locking semantics.
4. Confirm fresh database creation and Flyway V1–V5 execution against the agreed SQL Server image/version.

Member 1 source folders and V1/V2 migrations were kept byte-for-byte unchanged in this work.

## Member 2 — Payment Processing

### Implemented in the current project

- JDBC payment, inquiry and payment-history repositories.
- V3 payment support tables and V5 legacy-data backfill.
- Idempotency keys with SHA-256 request fingerprints, replay/conflict handling and configurable expiry.
- Wallet hold adapter and account/fraud-context bridges to Member 1 services.
- Payment state history, biller exchange records, callback logs and re-query task persistence.
- Support payment-history service and API endpoint.
- TopUpNet callback validation, duplicate handling, timeout handling and idempotent response refresh after asynchronous resolution.
- Startup recovery of persisted callback deadlines and unresolved re-query tasks.
- An opt-in SQL Server/Docker suite covering success, failure, replay, callback, recovery, concurrency and agent commission.

### Still required

1. Integrate with Member 4's final event contract. The current `ApplicationEventPublisher` use is an in-process Spring event, not RabbitMQ delivery or a transactional outbox. Completion/failure must be delivered only after the payment transaction commits.
2. Complete the customer-facing HTTP flow after Member 1 supplies JWT authentication. The API is intentionally not accepting customer IDs or roles from untrusted request data.
3. Decide whether expired idempotency records must be physically purged. They are logically expired and may be replaced when the same key is reused, but there is not yet a periodic cleanup job.
4. For multi-instance deployment, add a database lease/claim mechanism for re-query tasks. Current persisted due-times recover after a single-instance restart; they do not provide distributed scheduler ownership across several app replicas.
5. Convert the remaining Payment Processing pending test templates into tests with real Arrange/Act/Assert code. Do not merely remove `@Disabled` from empty templates.

## Member 3 — Biller Catalog, Fees, Adapters and Commissions

### Implemented in the current project

- ElectroCo REST/JSON, AquaCo SOAP/XML and TopUpNet asynchronous REST adapters.
- Adapter factory and biller exchange recording.
- SQL Server-backed biller/service catalog.
- SQL Server-backed fee policies and promotions, read at calculation time.
- Admin endpoints for catalog, fee policy and system configuration changes. These require an authenticated ADMIN principal and fail closed until Member 1 supplies it.
- Dynamic biller timeout and re-query delay configuration for newly initiated work.
- Commission persistence and idempotent agent-wallet credit adapter.
- Database-backed commission-rate lookup.

### Still required

1. Run the catalog, fee-policy, promotion and commission integration tests against SQL Server.
2. Add authenticated admin-controller tests after Member 1 supplies JWT/ADMIN role mapping.
3. Decide whether NetCo is part of the required deliverable. Its batch CSV adapter is not implemented and it is intentionally not seeded as an active biller.
4. Confirm the exact commission business rule with the team: commission is currently calculated as a configurable share of the payment fee and credited only after confirmed completion.
5. Add database-level tests for concurrent duplicate commission completion and wallet optimistic-lock conflict handling.

## Member 4 / cross-team dependencies (not changed here)

- RabbitMQ publisher/consumer contract and after-commit delivery/outbox.
- Notifications and notification-attempt storage.
- Settlement/reconciliation workflows and their pending tests.

## Validation status

The latest normal Maven run supplied by the user reported 225 executed tests passing, 0 failures, 0 errors and 61 skipped pending test templates. That run predates the new `PayLinkSqlServerPaymentIT` class and the final integration-test edits in this working copy.

In this environment, Java 21 syntax parsing, POM XML parsing, YAML parsing and Python mock-server syntax validation pass. Maven and Docker are not installed here, so neither the final Maven lifecycle nor SQL Server/Docker integration suite has been executed in this environment. Run `scripts/test-sqlserver-docker.ps1` on the Windows development machine to produce the real result.
