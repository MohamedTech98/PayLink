package com.paylink.fraud;

import com.paylink.accounts.VerificationLevel;
import java.math.BigDecimal;
import java.util.Optional;

class DailyLimitCheckHandler implements LimitCheckHandler {

    @Override
    public Optional<LimitDecision> check(
            final VerificationLevel level,
            final BigDecimal amount,
            final BigDecimal paidToday,
            final LimitConfig config) {
        final BigDecimal dailyLimit;
        if (level == VerificationLevel.BASIC) {
            dailyLimit = config.basicDailyLimit();
        } else {
            dailyLimit = config.verifiedDailyLimit();
        }
        if (paidToday.add(amount).compareTo(dailyLimit) > 0) {
            return Optional.of(new LimitDecision(false, RejectReason.DAILY_LIMIT_EXCEEDED));
        }
        return Optional.empty();
    }
}
