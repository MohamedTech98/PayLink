# Build fixes – 18 December 2026

This note records the fixes applied after the `mvn clean verify` compiler output supplied on 18 December 2026.

## Fixes applied

1. Added `org.springdoc:springdoc-openapi-starter-webmvc-ui:2.10.2` to `pom.xml`. The existing account and wallet controllers use Swagger annotations, and `OpenApiConfig` uses Swagger model classes. The dependency supplies those classes and the Swagger UI required by the Phase 2 checklist.
2. Added `ACCOUNT_BLOCKED` and `VELOCITY_EXCEEDED` to `RejectReason`. The existing Member 2 fraud handlers and `PaymentProcessingService` already use these enum values.
3. Updated `DailyLimitCheckHandler` to support both existing responsibilities:
   - the no-argument `LimitCheckHandler` role used internally by `LimitPolicy`;
   - the `(LimitPolicy, PaidAmountProvider)` `FraudCheckHandler` role used by `FraudCheckChain` and its tests.

The fraud-chain implementation loads counted payments for the Cairo calendar day and includes only `FUNDS_HELD`, `SENT_TO_BILLER`, `UNKNOWN`, and `COMPLETED` statuses.

## Ownership boundary

No files under `com/paylink/accounts`, `com/paylink/wallet`, account/wallet API, or Member 1 database migrations were changed for this fix. The only edits to existing source/configuration files were `pom.xml` (shared dependency configuration), `RejectReason.java`, and `DailyLimitCheckHandler.java`.

## Verification performed here

- Java 21 compilation of the complete `com.paylink.fraud` package with `-Xlint:all -Werror`: passed.
- Focused Java smoke checks for the standard fraud chain, Cairo-day boundaries, counted payment statuses, daily-limit acceptance/rejection, blocked accounts, and persistent velocity blocking: passed.
- `pom.xml` XML parsing: passed.
- Changed Java source checked for inline ternaries and lines longer than 120 characters: passed.

Maven is not installed in the review environment, so `mvn clean verify` and the full Spring/OpenAPI dependency resolution were not run here. Run the full Maven build locally after Maven downloads the new Springdoc dependency.

## Local verification

```powershell
mvn clean verify
```

If the build stops while downloading Springdoc, retry after network access to Maven Central is available. Once the build passes, start the application and verify:

- `http://localhost:8080/swagger-ui/index.html`
- `http://localhost:8080/v3/api-docs`
