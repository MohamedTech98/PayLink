package com.paylink.fees;

import java.math.BigDecimal;
import java.math.RoundingMode;

public class TieredFeeStrategy implements FeeStrategy {

    @Override
    public BigDecimal calculate(final BigDecimal amount, final FeeConfig config) {
        if (amount.compareTo(config.internetTierThreshold()) <= 0) {
            return config.internetLowTierFee().setScale(2, RoundingMode.HALF_UP);
        }
        return config.internetHighTierFee().setScale(2, RoundingMode.HALF_UP);
    }
}
