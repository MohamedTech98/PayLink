# Checkstyle fixes — 2026-12-18

## Context

The latest `mvn clean verify` stopped during the Checkstyle `validate-code-style` phase. It reported 32 findings: 29 `AvoidInlineConditionals` findings and 3 unused imports. No Java compilation or test execution occurred in that run.

## Changes made

The reported ternary operators were replaced with explicit `if`/`else` branches or null guards. The two unused imports were removed:

- `java.nio.charset.StandardCharsets` from `FeePolicyAdminController`.
- `com.paylink.payment.PaymentStateHistoryEntry` from `JdbcPaymentHistoryRepositoryAdapter`.
- `java.math.BigDecimal` from `JdbcPaymentInquiryRepositoryAdapter`.

The source files addressed were:

- `catalog/BillerCatalogAdminController.java`
- `catalog/BillerCatalogService.java`
- `fees/FeePolicyAdminController.java`
- `fees/JdbcCommissionStore.java`
- `integration/UnknownPaymentRetryScheduler.java`
- `payment/PaymentResolutionService.java`
- `payment/persistence/JdbcPaymentHistoryRepositoryAdapter.java`
- `payment/persistence/JdbcPaymentInquiryRepositoryAdapter.java`
- `payment/persistence/JdbcPaymentRepositoryAdapter.java`

No Checkstyle rule was disabled or weakened. No Member 1 source, account/wallet implementation, or Flyway migration was changed as part of this fix.

## Validation status

- Manually verified that all 30 reported inline conditional expressions were replaced.
- Checked the changed Java files for unused imports with a source-level import/name scan.
- Checked changed files for trailing whitespace.
- Full Checkstyle/Maven execution was not possible in this environment because Maven and the Checkstyle plugin are not installed and external Maven Central access is unavailable.

Run on the development machine:

```powershell
mvn checkstyle:check
mvn clean verify
```

The first command isolates Checkstyle. The second runs the complete project lifecycle after style checks pass.
