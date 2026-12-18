package com.paylink.fraud;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.accounts.VerificationLevel;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Blocked-account rule of FR-21 (BR-20): account_status Blocked, or blocked_until in the future.
 */
class AccountStatusCheckHandlerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    private final AccountStatusCheckHandler handler = new AccountStatusCheckHandler();

    private FraudCheckResult check(final boolean blocked, final Instant blockedUntil) {
        return handler.check(new FraudCheckContext(
                "account-1",
                VerificationLevel.VERIFIED,
                new BigDecimal("100.00"),
                blocked,
                blockedUntil,
                NOW));
    }

    @Test
    @DisplayName("An active account with no block | passed")
    void activeAccountPasses() {
        final FraudCheckResult result = check(false, null);

        assertThat(result.passed()).isTrue();
        assertThat(result.reason()).isNull();
    }

    @Test
    @DisplayName("A manually blocked account | rejected: account blocked")
    void manuallyBlockedAccountIsRejected() {
        final FraudCheckResult result = check(true, null);

        assertThat(result.passed()).isFalse();
        assertThat(result.reason()).isEqualTo(RejectReason.ACCOUNT_BLOCKED);
    }

    @Test
    @DisplayName("A temporary block still in the future | rejected: account blocked")
    void temporaryBlockInTheFutureIsRejected() {
        final FraudCheckResult result = check(false, NOW.plus(Duration.ofMinutes(10)));

        assertThat(result.passed()).isFalse();
        assertThat(result.reason()).isEqualTo(RejectReason.ACCOUNT_BLOCKED);
    }

    @Test
    @DisplayName("A temporary block that expired and an Active account | passed")
    void expiredBlockOnActiveAccountPasses() {
        final FraudCheckResult result = check(false, NOW.minus(Duration.ofMinutes(10)));

        assertThat(result.passed()).isTrue();
        assertThat(result.reason()).isNull();
    }

    @Test
    @DisplayName("Boundary: 1 ms before blocked_until is blocked, exactly at blocked_until is allowed")
    void blockEndsExactlyAtBlockedUntil() {
        final Instant blockedUntil = NOW.plusMillis(1);

        assertThat(check(false, blockedUntil).passed()).isFalse();
        assertThat(check(false, NOW).passed()).isTrue();
    }

    @Test
    @DisplayName("An expired blocked_until does not unblock an account whose status is Blocked")
    void blockedStatusWinsOverExpiredBlockedUntil() {
        final FraudCheckResult result = check(true, NOW.minus(Duration.ofMinutes(1)));

        assertThat(result.passed()).isFalse();
        assertThat(result.reason()).isEqualTo(RejectReason.ACCOUNT_BLOCKED);
    }
}
