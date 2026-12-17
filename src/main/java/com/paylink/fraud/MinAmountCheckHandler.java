package com.paylink.fraud;

import com.paylink.accounts.VerificationLevel;
import java.math.BigDecimal;
import java.util.Optional;

class MinAmountCheckHandler implements LimitCheckHandler {

    @Override
    public Optional<LimitDecision> check(
            final VerificationLevel level,
            final BigDecimal amount,
            final BigDecimal paidToday,
            final LimitConfig config) {
        if (amount.compareTo(config.minAmount()) < 0) {
            return Optional.of(new LimitDecision(false, RejectReason.BELOW_MINIMUM));
        }
        return Optional.empty();
    }
}
