package com.paylink.fees;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.function.Supplier;

public class CommissionCalculator {

    private final Supplier<BigDecimal> rateSupplier;

    public CommissionCalculator(final BigDecimal rate) {
        if (rate == null || rate.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("rate must be non-null and non-negative");
        }
        this.rateSupplier = () -> rate;
    }

    /** Uses a fresh persisted rate for every completed payment. */
    public CommissionCalculator(final Supplier<BigDecimal> rateSupplier) {
        this.rateSupplier = Objects.requireNonNull(rateSupplier, "rateSupplier");
    }

    public BigDecimal commissionFor(final BigDecimal fee) {
        if (fee == null || fee.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("fee must be non-null and non-negative");
        }
        final BigDecimal rate = rateSupplier.get();
        if (rate == null || rate.signum() < 0 || rate.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalStateException("Persisted agent commission rate must be between 0 and 1");
        }
        return fee.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }
}
