package com.paylink.fees;

import java.math.BigDecimal;
import java.math.RoundingMode;

public class CommissionCalculator {

    private final BigDecimal rate;

    public CommissionCalculator(final BigDecimal rate) {
        if (rate == null || rate.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("rate must be non-null and non-negative");
        }
        this.rate = rate;
    }

    public BigDecimal commissionFor(final BigDecimal fee) {
        if (fee == null || fee.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("fee must be non-null and non-negative");
        }
        return fee.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }
}
