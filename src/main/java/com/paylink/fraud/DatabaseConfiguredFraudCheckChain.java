package com.paylink.fraud;

import com.paylink.shared.config.SystemConfigService;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Objects;

/** Reads administrator-edited limits for each new payment, so updates apply without a restart. */
public final class DatabaseConfiguredFraudCheckChain extends FraudCheckChain {

    private static final BigDecimal DEFAULT_SINGLE_MIN = new BigDecimal("5.00");
    private static final BigDecimal DEFAULT_SINGLE_MAX = new BigDecimal("10000.00");
    private static final BigDecimal DEFAULT_BASIC_DAILY = new BigDecimal("5000.00");
    private static final BigDecimal DEFAULT_VERIFIED_DAILY = new BigDecimal("30000.00");
    private static final int DEFAULT_MAX_ATTEMPTS = 5;
    private static final int DEFAULT_WINDOW_SECONDS = 60;
    private static final int DEFAULT_BLOCK_MINUTES = 10;

    private final SystemConfigService config;
    private final PaidAmountProvider paidAmounts;
    private final VelocityAttemptProvider attempts;
    private final AccountBlocker accountBlocker;

    public DatabaseConfiguredFraudCheckChain(
            final SystemConfigService config,
            final PaidAmountProvider paidAmounts,
            final VelocityAttemptProvider attempts,
            final AccountBlocker accountBlocker) {
        super(java.util.List.of());
        this.config = Objects.requireNonNull(config, "config");
        this.paidAmounts = Objects.requireNonNull(paidAmounts, "paidAmounts");
        this.attempts = Objects.requireNonNull(attempts, "attempts");
        this.accountBlocker = Objects.requireNonNull(accountBlocker, "accountBlocker");
    }

    @Override
    public FraudCheckResult check(final FraudCheckContext context) {
        final LimitConfig currentLimits = new LimitConfig(
                decimal("limits.single.min", DEFAULT_SINGLE_MIN),
                decimal("limits.single.max", DEFAULT_SINGLE_MAX),
                decimal("limits.daily.basic", DEFAULT_BASIC_DAILY),
                decimal("limits.daily.verified", DEFAULT_VERIFIED_DAILY));
        final int maxAttempts = positiveInt("velocity.max_payments", DEFAULT_MAX_ATTEMPTS);
        final Duration window = Duration.ofSeconds(positiveInt(
                "velocity.window_seconds", DEFAULT_WINDOW_SECONDS));
        final Duration blockDuration = Duration.ofMinutes(positiveInt(
                "velocity.block_minutes", DEFAULT_BLOCK_MINUTES));
        return FraudCheckChain.standardPersistent(currentLimits, paidAmounts, attempts, accountBlocker,
                maxAttempts, window, blockDuration).check(context);
    }

    private BigDecimal decimal(final String key, final BigDecimal defaultValue) {
        final BigDecimal value = config.getDecimal(key, defaultValue);
        if (value == null || value.signum() < 0) {
            throw new IllegalStateException("Invalid system configuration value for " + key);
        }
        return value;
    }

    private int positiveInt(final String key, final int defaultValue) {
        final int value = config.getInt(key, defaultValue);
        if (value <= 0) {
            throw new IllegalStateException("Invalid system configuration value for " + key);
        }
        return value;
    }
}
