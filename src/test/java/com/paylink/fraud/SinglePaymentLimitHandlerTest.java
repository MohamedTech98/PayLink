package com.paylink.fraud;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.accounts.VerificationLevel;
import com.paylink.catalog.BillerServiceDefinition;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import java.util.List;

/**
 * Single-payment bounds of FR-18 (BR-03): minimum 5.00 and maximum 10,000.00 EGP.
 * The numbers are given through LimitConfig, as in production (BR-14).
 */
class SinglePaymentLimitHandlerTest {

    private final SinglePaymentLimitHandler handler = new SinglePaymentLimitHandler(new LimitConfig(
            new BigDecimal("5.00"), new BigDecimal("10000.00"),
            new BigDecimal("5000.00"), new BigDecimal("30000.00")));

    private FraudCheckResult check(final String amount) {
        return handler.check(new FraudCheckContext(
                "account-1",
                VerificationLevel.VERIFIED,
                new BigDecimal(amount),
                false,
                null,
                Instant.parse("2026-01-01T10:00:00Z")));
    }

    @Test
    @DisplayName("4.99 is just below the minimum | rejected: below minimum")
    void belowMinimumIsRejected() {
        final FraudCheckResult result = check("4.99");

        assertThat(result.passed()).isFalse();
        assertThat(result.reason()).isEqualTo(RejectReason.BELOW_MINIMUM);
    }

    @Test
    @DisplayName("5.00 is exactly the minimum | passed")
    void minimumIsAccepted() {
        final FraudCheckResult result = check("5.00");

        assertThat(result.passed()).isTrue();
        assertThat(result.reason()).isNull();
    }

    @Test
    @DisplayName("10,000.00 is exactly the maximum | passed")
    void maximumIsAccepted() {
        final FraudCheckResult result = check("10000.00");

        assertThat(result.passed()).isTrue();
        assertThat(result.reason()).isNull();
    }

    @Test
    @DisplayName("10,000.01 is just above the maximum | rejected: above maximum")
    void aboveMaximumIsRejected() {
        final FraudCheckResult result = check("10000.01");

        assertThat(result.passed()).isFalse();
        assertThat(result.reason()).isEqualTo(RejectReason.ABOVE_MAXIMUM);
    }

    @Test
    @DisplayName("Limits written without decimal places are still compared by value")
    void scaleDoesNotMatter() {
        assertThat(check("5").passed()).isTrue();
        assertThat(check("10000").passed()).isTrue();
    }

    @Test
    @DisplayName("The bounds come from the configuration, not from fixed values")
    void boundsComeFromConfig() {
        final SinglePaymentLimitHandler custom = new SinglePaymentLimitHandler(new LimitConfig(
                new BigDecimal("10.00"), new BigDecimal("500.00"),
                new BigDecimal("5000.00"), new BigDecimal("30000.00")));
        final FraudCheckContext context = new FraudCheckContext(
                "account-1", VerificationLevel.BASIC, new BigDecimal("9.99"),
                false, null, Instant.parse("2026-01-01T10:00:00Z"));

        assertThat(custom.check(context).reason()).isEqualTo(RejectReason.BELOW_MINIMUM);
    }

    @Test
    @DisplayName("Service-specific maximum is enforced even when the global maximum is higher")
    void serviceMaximumIsEnforced() {
        final BillerServiceDefinition topUp = new BillerServiceDefinition("MOBILE", "Mobile Top-up",
                "MOBILE", new BigDecimal("5.00"), new BigDecimal("5000.00"),
                List.of("mobileNumber"), true);
        final FraudCheckContext context = new FraudCheckContext("account-1", VerificationLevel.VERIFIED,
                new BigDecimal("5000.01"), false, null, Instant.parse("2026-01-01T10:00:00Z"), topUp);

        assertThat(handler.check(context).reason()).isEqualTo(RejectReason.ABOVE_MAXIMUM);
    }

    @Test
    @DisplayName("The effective minimum is the higher of global and service minimums")
    void serviceMinimumIntersectsGlobalMinimum() {
        final BillerServiceDefinition service = new BillerServiceDefinition("SPECIAL", "Special Service",
                "SPECIAL", new BigDecimal("10.00"), new BigDecimal("9000.00"), List.of("accountNumber"), true);
        final FraudCheckContext context = new FraudCheckContext("account-1", VerificationLevel.VERIFIED,
                new BigDecimal("9.99"), false, null, Instant.parse("2026-01-01T10:00:00Z"), service);

        assertThat(handler.check(context).reason()).isEqualTo(RejectReason.BELOW_MINIMUM);
    }

    @Test
    @DisplayName("The intersection accepts inclusive effective service and global boundaries")
    void intersectionBoundariesAreInclusive() {
        final BillerServiceDefinition service = new BillerServiceDefinition("MOBILE", "Mobile Top-up",
                "MOBILE", new BigDecimal("5.00"), new BigDecimal("5000.00"), List.of("mobileNumber"), true);
        final FraudCheckContext minimum = new FraudCheckContext("account-1", VerificationLevel.VERIFIED,
                new BigDecimal("5.00"), false, null, Instant.parse("2026-01-01T10:00:00Z"), service);
        final FraudCheckContext maximum = new FraudCheckContext("account-1", VerificationLevel.VERIFIED,
                new BigDecimal("5000.00"), false, null, Instant.parse("2026-01-01T10:00:00Z"), service);

        assertThat(handler.check(minimum).passed()).isTrue();
        assertThat(handler.check(maximum).passed()).isTrue();
    }
}
