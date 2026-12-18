# Member 2 and Member 3 Fixes

This note records changes made to the supplied project snapshot while preserving Member 1's unfinished shared foundation.

## Fixed without Member 1

### Member 3 — Fees
- Fixed fixed-fee and tiered-fee rounding so values with more than two decimal places use `HALF_UP` instead of throwing `ArithmeticException` from `BigDecimal.setScale(2)`.
- Added validation to `Promotion`: biller code and dates are required, the code is normalized, and the end date cannot precede the start date.

### Member 3 — Biller catalog
- Added validation that a biller has a code, name, protocol, and at least one service.
- Added validation that service code, name, and service type are nonblank before a definition is accepted.
- Added public read-only catalog endpoints for active billers and their active services; unknown or disabled billers return HTTP 404. The active-biller response now filters out disabled services too.

### Member 3 — Biller adapters
- Extended `BillerPaymentRequest` to distinguish the quoted bill amount from the amount being sent to the provider. Existing constructors remain compatible and default the payment amount to the full bill amount.
- AquaCo now rejects a payment amount greater than the quoted bill amount locally, using the documented provider error code `202`, before making an HTTP request.
- ElectroCo and TopUpNet send the explicit payment amount field.
- The adapter factory now rejects blank and case-normalized duplicate biller codes instead of silently overwriting an adapter.
- The retry scheduler now prevents duplicate in-process retry sequences for the same payment and stops rescheduling payments already marked for reconciliation.
- ElectroCo's signing secret is no longer given a production fallback. Docker requires `ELECTROCO_SIGNING_SECRET`; the local profile retains a clearly local-only development value.
- Docker now requires `TOPUPNET_CALLBACK_TOKEN` rather than silently using a publicly predictable fallback. The local profile retains a local-only value.

### Member 2 — Payment and inquiry validation
- Bill inquiry now validates a mobile top-up amount against the catalog's minimum/maximum and two-decimal rules before calling TopUpNet.
- Provider inquiry results are checked against the service's configured minimum/maximum as well as EGP positivity/precision.
- Payment confirmation rechecks the stored inquiry amount against the current service limits, so a catalog limit change cannot allow an out-of-range stale quote to be paid.

## Tests added
- Fixed/tiered fee rounding.
- AquaCo local overpayment rejection and EGP precision validation.
- Duplicate in-process retry-sequence prevention.
- Catalog rejection of invalid service metadata and public discovery endpoint behavior.
- Bill inquiry provider-quote bounds and pre-provider mobile top-up bounds.

## Deliberately not changed — Member 1 dependencies

The following remain untouched because Member 1's shared account/database work is not complete:

- `PaymentRepository`, `PaymentInquiryRepository`, and `PaymentHistoryRepository` database adapters.
- `WalletHoldPort` adapter and the actual wallet ledger/hold implementation.
- `PaymentActorProvider` and `PaymentExecutionContextProvider` authenticated account adapters.
- `AccountBlocker`, paid-amount provider, and persistent velocity-attempt provider implementations that depend on account/payment persistence.
- `CommissionStore` and `AgentWalletCreditPort` implementations over the database and wallet ledger.
- V2/V3 Flyway migrations and database-backed catalog, fee, and promotion persistence.

Member 2/3 endpoints remain conditional on the required adapters. This is intentional; no fake in-memory persistence or insecure client-supplied identity was added.

## Remaining Member 2/3 work requiring shared persistence

- Retry tasks and TopUpNet callback deadlines are still scheduled in memory. They need durable records and startup recovery after Member 1 supplies the schema/repository contracts.
- Catalog admin/customer REST endpoints and runtime admin updates still need the agreed authentication/authorization and persistence layer.
- End-to-end payment/commission execution cannot be verified until Member 1 supplies the repository, wallet, account-context, and actor adapters.

## Validation performed
- Compiled the dependency-free Java subset covering fee strategies, promotion, the payment request contract, AquaCo adapter, and adapter factory with Java 21.
- Ran a small Java smoke test confirming HALF_UP fee rounding and AquaCo's local overpayment rejection.
- Parsed `application.yml` as three valid YAML documents.
- Python syntax-checked `mocks/server.py`.
- A full Maven/JUnit/Checkstyle run was not possible in this environment because Maven is not installed. Run `mvn test` and `mvn validate` after importing the updated project into an environment with Maven.
