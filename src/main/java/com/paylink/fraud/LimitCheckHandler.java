package com.paylink.fraud;

import com.paylink.accounts.VerificationLevel;
import java.math.BigDecimal;
import java.util.Optional;

interface LimitCheckHandler {

    Optional<LimitDecision> check(
            VerificationLevel level,
            BigDecimal amount,
            BigDecimal paidToday,
            LimitConfig config);
}
