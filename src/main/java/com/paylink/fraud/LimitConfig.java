package com.paylink.fraud;

import java.math.BigDecimal;

public record LimitConfig(
        BigDecimal minAmount,
        BigDecimal maxAmount,
        BigDecimal basicDailyLimit,
        BigDecimal verifiedDailyLimit) {
}
