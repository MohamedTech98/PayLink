package com.paylink.fraud;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.accounts.VerificationLevel;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Velocity rule of FR-19 (BR-09, AMB-08) at rule level, using the in-memory VelocityRule.
 * A fake AccountBlocker stands for the account blocking owned by Member 1.
 */
class VelocityCheckHandlerTest {

    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
    private static final String ACCOUNT = "account-1";

    private final List<String> blockedAccounts = new ArrayList<>();
    private final List<Instant> blockedUntilValues = new ArrayList<>();
    private final VelocityCheckHandler handler = new VelocityCheckHandler(
            new VelocityRule(5, Duration.ofSeconds(60), Duration.ofMinutes(10)),
            (accountId, blockedUntil) -> {
                blockedAccounts.add(accountId);
                blockedUntilValues.add(blockedUntil);
            });

    private Instant at(final long seconds) {
        return T0.plusSeconds(seconds);
    }

    private FraudCheckResult attempt(
            final String accountId, final Instant now, final boolean blocked, final Instant blockedUntil) {
        return handler.check(new FraudCheckContext(
                accountId, VerificationLevel.VERIFIED, new BigDecimal("100.00"),
                blocked, blockedUntil, now));
    }

    private FraudCheckResult attempt(final Instant now) {
        return attempt(ACCOUNT, now, false, null);
    }

    private void fiveAllowedAttempts() {
        for (int i = 0; i < 5; i++) {
            assertThat(attempt(at(i * 10L)).passed()).isTrue();
        }
    }

    @Test
    @DisplayName("FR-19 | The first five attempts within 60 seconds pass and nothing is blocked")
    void fiveAttemptsPass() {
        fiveAllowedAttempts();

        assertThat(blockedAccounts).isEmpty();
    }

    @Test
    @DisplayName("FR-19 | The 6th attempt is rejected with VELOCITY_EXCEEDED and the account is blocked for 10 minutes")
    void sixthAttemptIsRejectedAndBlocksTheAccount() {
        fiveAllowedAttempts();

        final FraudCheckResult sixth = attempt(at(50));

        assertThat(sixth.passed()).isFalse();
        assertThat(sixth.reason()).isEqualTo(RejectReason.VELOCITY_EXCEEDED);
        assertThat(blockedAccounts).containsExactly(ACCOUNT);
        assertThat(blockedUntilValues).containsExactly(at(50).plus(Duration.ofMinutes(10)));
    }

    @Test
    @DisplayName("AMB-08 | After the block is stored, the next attempt is rejected with ACCOUNT_BLOCKED, not blocked again")
    void attemptDuringTheBlockIsAccountBlocked() {
        fiveAllowedAttempts();
        attempt(at(50));
        final Instant storedBlock = blockedUntilValues.get(0);

        final FraudCheckResult next = attempt(ACCOUNT, at(60), false, storedBlock);

        assertThat(next.passed()).isFalse();
        assertThat(next.reason()).isEqualTo(RejectReason.ACCOUNT_BLOCKED);
        assertThat(blockedAccounts).hasSize(1);
    }

    @Test
    @DisplayName("FR-19 | The block ends exactly at blocked_until and the account can pay again")
    void blockEndsAtBlockedUntil() {
        fiveAllowedAttempts();
        attempt(at(50));
        final Instant storedBlock = blockedUntilValues.get(0);

        assertThat(attempt(ACCOUNT, storedBlock.minusMillis(1), false, storedBlock).reason())
                .isEqualTo(RejectReason.ACCOUNT_BLOCKED);
        assertThat(attempt(ACCOUNT, storedBlock, false, storedBlock).passed()).isTrue();
    }

    @Test
    @DisplayName("AMB-08 | Attempts rejected as blocked are not counted by the velocity rule")
    void blockedAttemptsAreNotCounted() {
        for (int i = 0; i < 5; i++) {
            final FraudCheckResult blocked = attempt(ACCOUNT, at(i), true, null);
            assertThat(blocked.reason()).isEqualTo(RejectReason.ACCOUNT_BLOCKED);
        }

        for (int i = 0; i < 5; i++) {
            assertThat(attempt(at(10 + i)).passed()).isTrue();
        }
        assertThat(blockedAccounts).isEmpty();
    }

    @Test
    @DisplayName("A manually blocked account is rejected with ACCOUNT_BLOCKED and no velocity block is stored")
    void manuallyBlockedAccountIsNotBlockedAgain() {
        final FraudCheckResult result = attempt(ACCOUNT, at(0), true, null);

        assertThat(result.reason()).isEqualTo(RejectReason.ACCOUNT_BLOCKED);
        assertThat(blockedAccounts).isEmpty();
    }

    @Test
    @DisplayName("BR-09 | Another account is not affected by the block")
    void otherAccountsAreNotAffected() {
        fiveAllowedAttempts();
        attempt(at(50));

        assertThat(attempt("account-2", at(51), false, null).passed()).isTrue();
        assertThat(blockedAccounts).containsExactly(ACCOUNT);
    }
}
