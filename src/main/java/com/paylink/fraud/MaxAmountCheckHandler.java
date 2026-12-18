package com.paylink.fraud;

import com.paylink.accounts.VerificationLevel;
import java.math.BigDecimal;
import java.util.Optional;

class MaxAmountCheckHandler implements LimitCheckHandler {

    @Override
    public Optional<LimitDecision> check(
            final VerificationLevel level,
            final BigDecimal amount,
            final BigDecimal paidToday,
            final LimitConfig config) {
        if (amount.compareTo(config.maxAmount()) > 0) {
            return Optional.of(new LimitDecision(false, RejectReason.ABOVE_MAXIMUM));
        }
        return Optional.empty();
    }
}
