package com.paylink.fees;

import java.math.BigDecimal;
import java.math.RoundingMode;

public class PercentageFeeStrategy implements FeeStrategy {

    @Override
    public BigDecimal calculate(final BigDecimal amount, final FeeConfig config) {
        final BigDecimal percentageFee = amount
                .multiply(config.mobilePercentageRate())
                .setScale(2, RoundingMode.HALF_UP);
        final BigDecimal minimumFee = config.mobileMinimumFee().setScale(2, RoundingMode.HALF_UP);
        if (percentageFee.compareTo(minimumFee) < 0) {
            return minimumFee;
        }
        return percentageFee;
    }
}
