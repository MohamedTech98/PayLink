package com.paylink.fraud;

import com.paylink.accounts.VerificationLevel;
import java.math.BigDecimal;

public class LimitPolicy {

    public LimitPolicy(final LimitConfig config) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public LimitDecision check(
            final VerificationLevel level,
            final BigDecimal amount,
            final BigDecimal paidToday) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
