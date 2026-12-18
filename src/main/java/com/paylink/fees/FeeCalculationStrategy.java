package com.paylink.fees;

import java.math.BigDecimal;

/** Strategy contract for calculating a service fee for a bill amount. */
@FunctionalInterface
public interface FeeCalculationStrategy {
    BigDecimal calculate(BigDecimal billAmount);
}
