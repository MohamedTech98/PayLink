package com.paylink.fraud;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.accounts.VerificationLevel;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class PersistentVelocityCheckHandlerTest {
    private static final Instant NOW = Instant.parse("2026-12-17T10:00:00Z");

    @Test
    void rejectsSixthAttemptAndStartsTenMinuteBlock() {
        final AtomicInteger attemptCount = new AtomicInteger();
        final AtomicReference<Instant> blockedUntil = new AtomicReference<>();
        final PersistentVelocityCheckHandler handler = new PersistentVelocityCheckHandler(
                5, Duration.ofSeconds(60), Duration.ofMinutes(10),
                (accountId, since, through) -> attemptCount.incrementAndGet(),
                (accountId, until) -> blockedUntil.set(until));

        for (int attempt = 1; attempt <= 5; attempt++) {
            assertThat(handler.check(context(false, null)).passed()).isTrue();
        }
        final FraudCheckResult sixth = handler.check(context(false, null));

        assertThat(sixth.passed()).isFalse();
        assertThat(sixth.reason()).isEqualTo(RejectReason.VELOCITY_EXCEEDED);
        assertThat(blockedUntil.get()).isEqualTo(NOW.plus(Duration.ofMinutes(10)));
    }

    @Test
    void blockedAccountDoesNotConsumeAnotherVelocityCount() {
        final AtomicInteger queries = new AtomicInteger();
        final PersistentVelocityCheckHandler handler = new PersistentVelocityCheckHandler(
                5, Duration.ofSeconds(60), Duration.ofMinutes(10),
                (accountId, since, through) -> queries.incrementAndGet(),
                (accountId, until) -> { });

        final FraudCheckResult result = handler.check(context(true, NOW.plusSeconds(60)));

        assertThat(result.reason()).isEqualTo(RejectReason.ACCOUNT_BLOCKED);
        assertThat(queries.get()).isZero();
    }

    private static FraudCheckContext context(final boolean blocked, final Instant blockedUntil) {
        return new FraudCheckContext("account-1", VerificationLevel.BASIC,
                new BigDecimal("25.00"), blocked, blockedUntil, NOW);
    }
}
