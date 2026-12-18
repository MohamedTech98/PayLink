package com.paylink.fraud;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.accounts.VerificationLevel;
import com.paylink.payment.PaymentStatus;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The four real handlers in the order of AC-18.8 / AMB-32: amount range, blocked account,
 * daily limit, velocity. Persistence and account blocking are replaced by small fakes that
 * also show which handlers were reached.
 */
class StandardFraudCheckChainTest {

    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
    private static final String ACCOUNT = "account-1";

    private int dailyLookups;
    private int velocityEvaluations;
    private final List<Instant> blocks = new ArrayList<>();

    private final PaidAmountProvider paidAmounts = (accountId, window, statuses) -> {
        dailyLookups++;
        return new BigDecimal("0.00");
    };

    private final VelocityRule velocityRule = new VelocityRule(5, Duration.ofSeconds(60), Duration.ofMinutes(10)) {
        @Override
        public VelocityDecision evaluate(final String accountId, final Instant timestamp) {
            velocityEvaluations++;
            return super.evaluate(accountId, timestamp);
        }
    };

    private final FraudCheckChain chain = FraudCheckChain.standard(
            new LimitConfig(
                    new BigDecimal("5.00"), new BigDecimal("10000.00"),
                    new BigDecimal("5000.00"), new BigDecimal("30000.00")),
            paidAmounts,
            velocityRule,
            (accountId, blockedUntil) -> blocks.add(blockedUntil));

    private FraudCheckResult attempt(
            final VerificationLevel level, final String amount, final boolean blocked, final long seconds) {
        return chain.check(new FraudCheckContext(
                ACCOUNT, level, new BigDecimal(amount),
                blocked, null, T0.plusSeconds(seconds)));
    }

    private FraudCheckResult attempt(final String amount) {
        return attempt(VerificationLevel.BASIC, amount, false, 0);
    }

    private void fiveValidAttempts() {
        for (int i = 0; i < 5; i++) {
            assertThat(attempt(VerificationLevel.VERIFIED, "100.00", false, i).passed()).isTrue();
        }
    }

    @Test
    @DisplayName("AC-18.8 | When every check passes the result is success and every handler ran")
    void allChecksPass() {
        final FraudCheckResult result = attempt("100.00");

        assertThat(result.passed()).isTrue();
        assertThat(result.reason()).isNull();
        assertThat(dailyLookups).isEqualTo(1);
        assertThat(velocityEvaluations).isEqualTo(1);
    }

    @Test
    @DisplayName("The amount handler can reject: below the minimum and above the maximum")
    void amountHandlerRejects() {
        assertThat(attempt("4.99").reason()).isEqualTo(RejectReason.BELOW_MINIMUM);
        assertThat(attempt(VerificationLevel.VERIFIED, "10000.01", false, 0).reason())
                .isEqualTo(RejectReason.ABOVE_MAXIMUM);
    }

    @Test
    @DisplayName("The blocked-account handler can reject")
    void blockedAccountHandlerRejects() {
        final FraudCheckResult result = attempt(VerificationLevel.BASIC, "100.00", true, 0);

        assertThat(result.reason()).isEqualTo(RejectReason.ACCOUNT_BLOCKED);
    }

    @Test
    @DisplayName("The daily-limit handler can reject")
    void dailyLimitHandlerRejects() {
        assertThat(attempt("5000.01").reason()).isEqualTo(RejectReason.DAILY_LIMIT_EXCEEDED);
    }

    @Test
    @DisplayName("The velocity handler can reject the 6th attempt and blocks the account for 10 minutes")
    void velocityHandlerRejects() {
        fiveValidAttempts();

        final FraudCheckResult sixth = attempt(VerificationLevel.VERIFIED, "100.00", false, 50);

        assertThat(sixth.reason()).isEqualTo(RejectReason.VELOCITY_EXCEEDED);
        assertThat(blocks).containsExactly(T0.plusSeconds(50).plus(Duration.ofMinutes(10)));
    }

    @Test
    @DisplayName("A rejection by the amount handler stops the chain: no daily lookup, no velocity count")
    void amountRejectionStopsTheChain() {
        attempt("4.99");

        assertThat(dailyLookups).isZero();
        assertThat(velocityEvaluations).isZero();
    }

    @Test
    @DisplayName("A rejection by the blocked-account handler stops the chain: no daily lookup, no velocity count")
    void blockedRejectionStopsTheChain() {
        attempt(VerificationLevel.BASIC, "100.00", true, 0);

        assertThat(dailyLookups).isZero();
        assertThat(velocityEvaluations).isZero();
    }

    @Test
    @DisplayName("A rejection by the daily-limit handler stops the chain: the velocity rule is not evaluated")
    void dailyRejectionStopsTheChain() {
        attempt("5000.01");

        assertThat(dailyLookups).isEqualTo(1);
        assertThat(velocityEvaluations).isZero();
        assertThat(blocks).isEmpty();
    }

    @Test
    @DisplayName("AC-18.8 | An invalid amount from a blocked account reports the amount reason")
    void amountReasonComesBeforeBlockedReason() {
        final FraudCheckResult result = attempt(VerificationLevel.BASIC, "4.99", true, 0);

        assertThat(result.reason()).isEqualTo(RejectReason.BELOW_MINIMUM);
    }

    @Test
    @DisplayName("AMB-32 | A blocked account that also exceeds the daily limit reports the blocked reason")
    void blockedReasonComesBeforeDailyReason() {
        final FraudCheckResult result = attempt(VerificationLevel.BASIC, "5000.01", true, 0);

        assertThat(result.reason()).isEqualTo(RejectReason.ACCOUNT_BLOCKED);
    }

    @Test
    @DisplayName("AMB-32 | An amount above the maximum that also exceeds the daily limit reports the amount reason")
    void amountReasonComesBeforeDailyReason() {
        final FraudCheckResult result = attempt(VerificationLevel.BASIC, "10000.01", false, 0);

        assertThat(result.reason()).isEqualTo(RejectReason.ABOVE_MAXIMUM);
    }

    @Test
    @DisplayName("AMB-32 | A 6th attempt that also exceeds the daily limit reports the daily reason and does not block")
    void dailyReasonComesBeforeVelocityReason() {
        fiveValidAttempts();

        final FraudCheckResult sixth = attempt(VerificationLevel.BASIC, "5000.01", false, 50);

        assertThat(sixth.reason()).isEqualTo(RejectReason.DAILY_LIMIT_EXCEEDED);
        assertThat(blocks).isEmpty();
    }

    @Test
    @DisplayName("The daily lookup receives the four counted statuses")
    void dailyLookupUsesTheCountedStatuses() {
        final List<Set<PaymentStatus>> received = new ArrayList<>();
        final FraudCheckChain other = FraudCheckChain.standard(
                new LimitConfig(
                        new BigDecimal("5.00"), new BigDecimal("10000.00"),
                        new BigDecimal("5000.00"), new BigDecimal("30000.00")),
                (accountId, window, statuses) -> {
                    received.add(statuses);
                    return new BigDecimal("0.00");
                },
                new VelocityRule(5, Duration.ofSeconds(60), Duration.ofMinutes(10)),
                (accountId, blockedUntil) -> blocks.add(blockedUntil));

        other.check(new FraudCheckContext(
                ACCOUNT, VerificationLevel.BASIC, new BigDecimal("100.00"),
                false, null, T0));

        assertThat(received).hasSize(1);
        assertThat(received.get(0)).containsExactlyInAnyOrder(
                PaymentStatus.FUNDS_HELD, PaymentStatus.SENT_TO_BILLER,
                PaymentStatus.UNKNOWN, PaymentStatus.COMPLETED);
    }
}
