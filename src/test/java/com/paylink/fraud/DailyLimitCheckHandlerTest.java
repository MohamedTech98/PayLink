package com.paylink.fraud;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.accounts.VerificationLevel;
import com.paylink.payment.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Daily-limit rule of FR-18 with the decisions AMB-01 (Cairo day, counted statuses) and
 * AMB-02 (bill amount only, exact limit accepted). The historical total comes from a fake provider.
 */
class DailyLimitCheckHandlerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    private final LimitPolicy policy = new LimitPolicy(new LimitConfig(
            new BigDecimal("5.00"), new BigDecimal("10000.00"),
            new BigDecimal("5000.00"), new BigDecimal("30000.00")));

    private final List<DayWindow> windows = new ArrayList<>();
    private final List<Set<PaymentStatus>> statusSets = new ArrayList<>();
    private final List<String> accounts = new ArrayList<>();

    private FraudCheckResult check(
            final VerificationLevel level, final String amount, final String paidToday, final Instant now) {
        final PaidAmountProvider provider = (accountId, window, statuses) -> {
            accounts.add(accountId);
            windows.add(window);
            statusSets.add(statuses);
            return new BigDecimal(paidToday);
        };
        final DailyLimitCheckHandler handler = new DailyLimitCheckHandler(policy, provider);
        return handler.check(new FraudCheckContext(
                "account-1", level, new BigDecimal(amount), false, null, now));
    }

    private FraudCheckResult check(final VerificationLevel level, final String amount, final String paidToday) {
        return check(level, amount, paidToday, NOW);
    }

    @Test
    @DisplayName("AC-18.4 | Basic: a daily total of exactly 5,000.00 | passed")
    void basicExactLimitIsAccepted() {
        assertThat(check(VerificationLevel.BASIC, "300.00", "4700.00").passed()).isTrue();
    }

    @Test
    @DisplayName("Basic: one cent above 5,000.00 | rejected: daily limit exceeded")
    void basicOneCentAboveIsRejected() {
        final FraudCheckResult result = check(VerificationLevel.BASIC, "300.01", "4700.00");

        assertThat(result.passed()).isFalse();
        assertThat(result.reason()).isEqualTo(RejectReason.DAILY_LIMIT_EXCEEDED);
    }

    @Test
    @DisplayName("AC-18.3 | Basic: 4,800.00 paid and 300.00 more | rejected: daily limit exceeded")
    void basicAcceptanceExampleIsRejected() {
        final FraudCheckResult result = check(VerificationLevel.BASIC, "300.00", "4800.00");

        assertThat(result.reason()).isEqualTo(RejectReason.DAILY_LIMIT_EXCEEDED);
    }

    @Test
    @DisplayName("Verified: exactly 30,000.00 passes and one cent above is rejected")
    void verifiedLimitBoundary() {
        assertThat(check(VerificationLevel.VERIFIED, "300.00", "29700.00").passed()).isTrue();

        final FraudCheckResult result = check(VerificationLevel.VERIFIED, "300.01", "29700.00");
        assertThat(result.reason()).isEqualTo(RejectReason.DAILY_LIMIT_EXCEEDED);
    }

    @Test
    @DisplayName("The limit depends on the verification level: 6,000.00 fails for Basic, passes for Verified")
    void limitIsChosenByVerificationLevel() {
        assertThat(check(VerificationLevel.BASIC, "6000.00", "0.00").reason())
                .isEqualTo(RejectReason.DAILY_LIMIT_EXCEEDED);
        assertThat(check(VerificationLevel.VERIFIED, "6000.00", "0.00").passed()).isTrue();
    }

    @Test
    @DisplayName("The current bill amount is included in the check even when nothing was paid today")
    void currentAmountIsIncluded() {
        assertThat(check(VerificationLevel.BASIC, "5000.00", "0.00").passed()).isTrue();
        assertThat(check(VerificationLevel.BASIC, "5000.01", "0.00").passed()).isFalse();
    }

    @Test
    @DisplayName("AMB-01 | only FundsHeld, SentToBiller, Unknown and Completed payments are counted")
    void onlyTheDocumentedStatusesAreCounted() {
        check(VerificationLevel.BASIC, "100.00", "0.00");

        assertThat(statusSets).hasSize(1);
        assertThat(statusSets.get(0)).containsExactlyInAnyOrder(
                PaymentStatus.FUNDS_HELD,
                PaymentStatus.SENT_TO_BILLER,
                PaymentStatus.UNKNOWN,
                PaymentStatus.COMPLETED);
        assertThat(statusSets.get(0)).doesNotContain(
                PaymentStatus.INITIATED,
                PaymentStatus.REJECTED,
                PaymentStatus.FAILED,
                PaymentStatus.REFUNDED);
    }

    @Test
    @DisplayName("AMB-01 | the total is read for the Cairo day window of the payment, for this account")
    void totalIsReadForTheCairoDay() {
        // 2026-01-01 10:00 UTC is 12:00 in Cairo (UTC+2): the day is 2025-12-31 22:00Z to 2026-01-01 22:00Z.
        check(VerificationLevel.BASIC, "100.00", "0.00");

        assertThat(accounts).containsExactly("account-1");
        assertThat(windows).containsExactly(new DayWindow(
                Instant.parse("2025-12-31T22:00:00Z"), Instant.parse("2026-01-01T22:00:00Z")));
    }

    @Test
    @DisplayName("AC-18.9 | 23:59 and 00:01 Cairo time use different day windows")
    void midnightStartsANewWindow() {
        check(VerificationLevel.BASIC, "300.00", "4800.00", Instant.parse("2026-01-01T21:59:00Z"));
        check(VerificationLevel.BASIC, "300.00", "0.00", Instant.parse("2026-01-01T22:01:00Z"));

        assertThat(windows.get(0).endExclusive()).isEqualTo(Instant.parse("2026-01-01T22:00:00Z"));
        assertThat(windows.get(1).startInclusive()).isEqualTo(Instant.parse("2026-01-01T22:00:00Z"));
        assertThat(windows.get(0)).isNotEqualTo(windows.get(1));
    }
}
