package com.paylink.fraud;

import java.util.List;

/**
 * Runs the fraud handlers in order and stops at the first rejection.
 */
public class FraudCheckChain {

    private final List<FraudCheckHandler> handlers;

    /**
     * The PayLink fraud chain. The order follows Requirements.md AC-18.8 and AMB-32:
     * amount range, blocked account, daily limit, velocity. The first failing check decides
     * the reason.
     */
    public static FraudCheckChain standard(
            final LimitConfig limitConfig,
            final PaidAmountProvider paidAmounts,
            final VelocityRule velocityRule,
            final AccountBlocker accountBlocker) {
        return new FraudCheckChain(List.of(
                new SinglePaymentLimitHandler(limitConfig),
                new AccountStatusCheckHandler(),
                new DailyLimitCheckHandler(new LimitPolicy(limitConfig), paidAmounts),
                new VelocityCheckHandler(velocityRule, accountBlocker)));
    }


    /** Persistent variant used by Payment Processing after it registers a new payment attempt. */
    public static FraudCheckChain standardPersistent(
            final LimitConfig limitConfig,
            final PaidAmountProvider paidAmounts,
            final VelocityAttemptProvider attempts,
            final AccountBlocker accountBlocker) {
        return standardPersistent(limitConfig, paidAmounts, attempts, accountBlocker, 5,
                java.time.Duration.ofSeconds(60), java.time.Duration.ofMinutes(10));
    }

    public static FraudCheckChain standardPersistent(
            final LimitConfig limitConfig,
            final PaidAmountProvider paidAmounts,
            final VelocityAttemptProvider attempts,
            final AccountBlocker accountBlocker,
            final int maxAttempts,
            final java.time.Duration window,
            final java.time.Duration blockDuration) {
        return new FraudCheckChain(List.of(
                new SinglePaymentLimitHandler(limitConfig),
                new AccountStatusCheckHandler(),
                new DailyLimitCheckHandler(new LimitPolicy(limitConfig), paidAmounts),
                new PersistentVelocityCheckHandler(maxAttempts, window, blockDuration,
                        attempts, accountBlocker)));
    }

    public FraudCheckChain(final List<FraudCheckHandler> handlers) {
        this.handlers = List.copyOf(handlers);
    }

    public FraudCheckResult check(final FraudCheckContext context) {
        for (final FraudCheckHandler handler : handlers) {
            final FraudCheckResult result = handler.check(context);
            if (!result.passed()) {
                return result;
            }
        }
        return FraudCheckResult.pass();
    }
}
