package com.paylink.fraud;

import static com.paylink.accounts.VerificationLevel.BASIC;
import static com.paylink.accounts.VerificationLevel.VERIFIED;
import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.accounts.VerificationLevel;
import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Coded test cases of docs/testing/PayLink_Test_Cases.md.
 * Credits: test case templates and the Arrange-Act-Assert / Given-When-Then mapping come from
 * Lab 6 (Software Testing, Advanced Software Engineering); the oracle is the PayLink project brief.
 */
/**
 * Rule-level version of TC-40 to TC-49 (limits apply to the bill amount, not the fee: AMB-02).
 * The full-stack version (payment status, "no hold" in the wallet) is added in Phase 2.
 */
class LimitPolicyTest {

    private final LimitPolicy policy = new LimitPolicy(new LimitConfig(
            new BigDecimal("5.00"), new BigDecimal("10000.00"),
            new BigDecimal("5000.00"), new BigDecimal("30000.00")));

    private LimitDecision check(final VerificationLevel level, final String amount, final String paidToday) {
        return policy.check(level, new BigDecimal(amount), new BigDecimal(paidToday));
    }

    @Test
    @DisplayName("TC-40 | BR-02, FR-18 | boundary: 4.99 just below the minimum | rejected: below minimum")
    void tc40_belowMinimumIsRejected() {
        final LimitDecision decision = check(VERIFIED, "4.99", "0.00");
        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reason()).isEqualTo(RejectReason.BELOW_MINIMUM);
    }

    @Test
    @DisplayName("TC-41 | BR-02 | boundary: 5.00 on the minimum | accepted")
    void tc41_exactlyTheMinimumIsAccepted() {
        assertThat(check(VERIFIED, "5.00", "0.00").allowed()).isTrue();
    }

    @Test
    @DisplayName("TC-42 | BR-02 | boundary: 10,000.00 on the maximum | accepted")
    void tc42_exactlyTheMaximumIsAccepted() {
        assertThat(check(VERIFIED, "10000.00", "0.00").allowed()).isTrue();
    }

    @Test
    @DisplayName("TC-43 | BR-02, FR-18 | boundary: 10,000.01 just above the maximum | rejected: above maximum")
    void tc43_aboveMaximumIsRejected() {
        final LimitDecision decision = check(VERIFIED, "10000.01", "0.00");
        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reason()).isEqualTo(RejectReason.ABOVE_MAXIMUM);
    }

    @ParameterizedTest(name = "TC-44 pay {0} -> rejected")
    @CsvSource({"0.00", "-5.00"})
    @DisplayName("TC-44 | BR-02, FR-18 | boundary: 0.00 edge of invalid, -5.00 negative | rejected")
    void tc44_zeroAndNegativeAmountsAreRejected(final String amount) {
        final LimitDecision decision = check(VERIFIED, amount, "0.00");
        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reason()).isEqualTo(RejectReason.BELOW_MINIMUM);
    }

    @Test
    @DisplayName("TC-45 | BR-01, AMB-02 | boundary: Basic pays exactly 5,000.00, fee not counted | accepted")
    void tc45_basicCanPayExactlyTheDailyLimitInOnePayment() {
        assertThat(check(BASIC, "5000.00", "0.00").allowed()).isTrue();
    }

    @Test
    @DisplayName("TC-46 | BR-01 | boundary: daily total exactly 5,000.00 | accepted")
    void tc46_basicDailyTotalExactlyAtTheLimitIsAccepted() {
        assertThat(check(BASIC, "1000.00", "4000.00").allowed()).isTrue();
    }

    @Test
    @DisplayName("TC-47 | BR-01, FR-18 | boundary: daily total 5,000.01 | rejected: daily limit")
    void tc47_basicDailyTotalAboveTheLimitIsRejected() {
        final LimitDecision decision = check(BASIC, "1000.01", "4000.00");
        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reason()).isEqualTo(RejectReason.DAILY_LIMIT_EXCEEDED);
    }

    @Test
    @DisplayName("TC-48 | BR-01 | boundary: daily total exactly 30,000.00 | accepted")
    void tc48_verifiedDailyTotalExactlyAtTheLimitIsAccepted() {
        assertThat(check(VERIFIED, "1000.00", "29000.00").allowed()).isTrue();
    }

    @Test
    @DisplayName("TC-49 | BR-01, FR-18 | boundary: daily total 30,000.01 | rejected: daily limit")
    void tc49_verifiedDailyTotalAboveTheLimitIsRejected() {
        final LimitDecision decision = check(VERIFIED, "1000.01", "29000.00");
        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reason()).isEqualTo(RejectReason.DAILY_LIMIT_EXCEEDED);
    }
}
