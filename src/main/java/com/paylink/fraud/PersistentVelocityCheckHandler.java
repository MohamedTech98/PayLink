package com.paylink.fraud;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Production velocity rule backed by persisted payment attempts, rather than process-local memory.
 * The payment is registered before the fraud chain runs, so the sixth attempt sees a count of 6.
 */
public class PersistentVelocityCheckHandler implements FraudCheckHandler {
    private final int maxAttempts;
    private final Duration window;
    private final Duration blockDuration;
    private final VelocityAttemptProvider attempts;
    private final AccountBlocker accountBlocker;

    public PersistentVelocityCheckHandler(
            final int maxAttempts,
            final Duration window,
            final Duration blockDuration,
            final VelocityAttemptProvider attempts,
            final AccountBlocker accountBlocker) {
        if (maxAttempts < 1 || window.isNegative() || window.isZero()
                || blockDuration.isNegative() || blockDuration.isZero()) {
            throw new IllegalArgumentException("Velocity rule settings must be positive");
        }
        this.maxAttempts = maxAttempts;
        this.window = Objects.requireNonNull(window, "window");
        this.blockDuration = Objects.requireNonNull(blockDuration, "blockDuration");
        this.attempts = Objects.requireNonNull(attempts, "attempts");
        this.accountBlocker = Objects.requireNonNull(accountBlocker, "accountBlocker");
    }

    @Override
    public FraudCheckResult check(final FraudCheckContext context) {
        if (context.accountBlocked()
                || context.blockedUntil() != null && context.now().isBefore(context.blockedUntil())) {
            return FraudCheckResult.reject(RejectReason.ACCOUNT_BLOCKED);
        }

        final Instant since = context.now().minus(window);
        final int count = attempts.countAttempts(context.accountId(), since, context.now());
        if (count <= maxAttempts) {
            return FraudCheckResult.pass();
        }

        accountBlocker.blockUntil(context.accountId(), context.now().plus(blockDuration));
        return FraudCheckResult.reject(RejectReason.VELOCITY_EXCEEDED);
    }
}
