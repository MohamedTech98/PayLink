# PayLink pending-test review

## Scope and preservation

- Reviewed the 13 classes under `src/test/java/com/paylink/pending/` from the supplied `PayLink (2).zip`.
- No production Java files, database migrations, configuration, or other members' implementation files were changed.
- Seven pending skeletons were replaced with real unit tests against existing production components. The tests are explicitly labelled `unit scope` where they verify a component contract rather than the complete end-to-end scenario.
- The remaining 56 scenarios are still disabled. Their original Given/When/Then descriptions are retained; they were not enabled as empty tests.

## Changes made

| Test case | Change | What is actually verified |
|---|---|---|
| TC-23 | Activated | `BillerCatalogService.addOrReplace` stores a service with the requested 5.00–10,000.00 amount bounds. This is catalog-service coverage, not an authenticated admin HTTP test. |
| TC-24 | Activated | `BillInquiryService` returns a 350.00 bill amount, 2.50 fee and 352.50 total from a mocked ElectroCo response. |
| TC-25 | Activated | `BillInquiryService` rejects an unknown service before resolving/calling a biller adapter. |
| TC-26 | Activated | A confirmed provider refusal is mapped to `BILL_NOT_FOUND`; no inquiry or history record is persisted. |
| TC-65 | Activated | `UnknownPaymentRetryScheduler` schedules exactly three status checks at 60, 300 and 900 seconds. This verifies scheduling, not SQL task persistence or the full Unknown-payment resolution flow. |
| TC-85 | Activated | `AgentCommissionService` records and credits a 40% commission on the completion-event path and ignores a duplicate completion event. This is service-level coverage, not a full payment-state integration test. |
| TC-86 | Activated | A completed payment without an agent creates no commission record and no wallet credit. |

## Remaining disabled scenarios

| Class | Still disabled | Reason |
|---|---:|---|
| `AccountsAccessPendingTest` | TC-01–TC-07 (7) | The scenarios combine registration/login, token authentication, role authorization and protected endpoints. The project has account registration/verification services, but no implemented login/token/security layer to test the requested authentication cases. Some service-level behavior is already covered by `AccountServiceTest` and fraud-limit tests. |
| `AgentCommissionPendingTest` | TC-81, TC-84, TC-87 (3) | Full agent payment and failure lifecycle integration, plus role-protected admin endpoint behavior, are not covered by the available service-only commission API. |
| `AuditAdminPendingTest` | TC-101–TC-104 (4) | Audit-write helpers and admin configuration endpoints exist, but the requested full audit readback for all financial entry types and daily-total reporting are not implemented/tested as the specified end-to-end workflows. TC-103 also requires a persisted payment/history fixture and support-role enforcement. |
| `BillerOutcomesPendingTest` | TC-61–TC-64, TC-66–TC-74 (13) | These require integrated payment execution with wallet holds/captures/releases, biller outcomes/timeouts, callback persistence, or independent biller resilience. Adapter contract tests and state-machine tests cover component behavior, but not these complete workflows. |
| `CatalogInquiryPendingTest` | TC-21, TC-22 (2) | TC-21/22 catalog behavior is already covered by `BillerCatalogServiceTest`. TC-23–TC-26 now have focused catalog/inquiry service-level tests; authenticated admin behavior and full provider workflows remain outside those unit tests. |
| `ExtensibilityPendingTest` | TC-105 (1) | Factory resolution and adapter contracts have active tests, but the requested new-biller payment plus module-diff/unchanged-files check is not an executable unit test in the current project. |
| `FraudPendingTest` | TC-55–TC-57 (3) | Account block/unblock and fraud handlers have active unit coverage. The pending scenarios additionally require authenticated support/customer flows and assertions across payment state and wallet ledger/hold effects. |
| `IdempotencyPendingTest` | TC-75–TC-80 (6) | `PaymentProcessingServiceTest` already covers replay without repeating payment work and conflicting reuse of a key. Per-customer database uniqueness, 24-hour persistence, separate-key creation and concurrent requests require SQL Server integration tests. |
| `NotificationsPendingTest` | TC-88–TC-92 (5) | No notification/outbox/provider retry implementation is present in the source tree. |
| `PaymentLifecyclePendingTest` | TC-60 (1) | Payment transitions are unit-tested, but durable state-history recording for the full sequence is not verified by an implemented persistence integration test. |
| `ReconciliationPendingTest` | TC-97–TC-100 (4) | A reconciliation-file ingestion/comparison workflow is not implemented in the current source tree. An Unknown-payment waiting flag alone does not implement settlement reconciliation. |
| `RefundPendingTest` | TC-93–TC-96 (4) | Wallet hold release exists and is tested, but there is no refund-request/approval workflow, atomic Failed-to-Refunded orchestration, or support-role approval path. |
| `WalletLedgerPendingTest` | TC-11 (1) | Agent cash top-up, ledger entry and audit behavior are already covered at service level by `WalletServiceTest`; the pending scenario is a full authenticated workflow. |

## Expected test-count change

The user's last confirmed full-suite result was 290 tests: 229 passed, 0 failed, 0 errors and 61 skipped. This update activates seven of the existing 61 tests (it does not add new test methods). If they compile and pass in the user's environment, the expected result is **290 tests, 236 passed, 0 failed, 0 errors and 54 skipped**. This is an expectation, not a claimed execution result: Maven is not installed in the environment where this archive was prepared, so the modified tests could not be run here.

## Commands to verify on the project machine

Run the three changed test classes first:

```powershell
mvn -Dtest="AgentCommissionPendingTest,BillerOutcomesPendingTest,CatalogInquiryPendingTest" test
```

Then run the full unit-test suite:

```powershell
mvn clean test
```

Do not remove `@Disabled` from the remaining skeletons unless each scenario is implemented with real setup, execution and assertions. For the SQL-backed/payment-provider workflows, use the project's documented Docker/SQL Server integration-test script and verify the integration-test result separately.
