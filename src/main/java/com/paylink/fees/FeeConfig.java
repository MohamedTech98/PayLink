package com.paylink.fees;

import java.math.BigDecimal;

public record FeeConfig(
        BigDecimal fixedUtilityFee,
        BigDecimal mobilePercentageRate,
        BigDecimal mobileMinimumFee,
        BigDecimal internetTierThreshold,
        BigDecimal internetLowTierFee,
        BigDecimal internetHighTierFee,
        Promotion promotion) {
}
