package com.paylink.catalog;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/** A billable service offered by one biller. */
public record BillerServiceDefinition(String code, String name, String serviceType,
        BigDecimal minimumAmount, BigDecimal maximumAmount, List<String> requiredInputFields,
        boolean active) {
    public BillerServiceDefinition {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(serviceType, "serviceType");
        Objects.requireNonNull(minimumAmount, "minimumAmount");
        Objects.requireNonNull(maximumAmount, "maximumAmount");
        requiredInputFields = List.copyOf(requiredInputFields);
        if (minimumAmount.signum() < 0 || maximumAmount.compareTo(minimumAmount) < 0) {
            throw new IllegalArgumentException("Invalid service amount range");
        }
    }

    public BillerServiceDefinition withActive(final boolean enabled) {
        return new BillerServiceDefinition(code, name, serviceType, minimumAmount, maximumAmount,
                requiredInputFields, enabled);
    }
}
