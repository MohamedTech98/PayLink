package com.paylink.fraud;

import com.paylink.accounts.VerificationLevel;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public class LimitPolicy {

    private final LimitConfig config;
    private final List<LimitCheckHandler> handlers;

    public LimitPolicy(final LimitConfig config) {
        this(config, List.of(
                new MinAmountCheckHandler(),
                new MaxAmountCheckHandler(),
                new DailyLimitCheckHandler()));
    }

    LimitPolicy(final LimitConfig config, final List<LimitCheckHandler> handlers) {
        if (config == null) {
            throw new IllegalArgumentException("config must not be null");
        }
        if (handlers == null) {
            throw new IllegalArgumentException("handlers must not be null");
        }
        this.config = config;
        this.handlers = List.copyOf(handlers);
    }

    public LimitDecision check(
            final VerificationLevel level,
            final BigDecimal amount,
            final BigDecimal paidToday) {
        if (level == null || amount == null || paidToday == null) {
            throw new IllegalArgumentException("level, amount, and paidToday must not be null");
        }
        for (final LimitCheckHandler handler : handlers) {
            final Optional<LimitDecision> decision = handler.check(level, amount, paidToday, config);
            if (decision.isPresent()) {
                return decision.get();
            }
        }
        return new LimitDecision(true, null);
    }
}
