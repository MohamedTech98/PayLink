package com.paylink.fees;

import java.math.BigDecimal;
import java.math.RoundingMode;

public class FixedFeeStrategy implements FeeStrategy {

    @Override
    public BigDecimal calculate(final BigDecimal amount, final FeeConfig config) {
        return config.fixedUtilityFee().setScale(2, RoundingMode.HALF_UP);
    }
}
