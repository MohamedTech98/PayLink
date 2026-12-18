package com.paylink.fraud;

import com.paylink.catalog.BillerServiceDefinition;
import java.math.BigDecimal;

/**
 * Enforces the intersection of global and biller-service single-payment amount
 * ranges (FR-18).
 * The fee is not part of the amount (AMB-02); both bounds are inclusive.
 */
public class SinglePaymentLimitHandler implements FraudCheckHandler {

    private final LimitConfig config;

    public SinglePaymentLimitHandler(final LimitConfig config) {
        this.config = config;
    }

    @Override
    public FraudCheckResult check(final FraudCheckContext context) {
        final BillerServiceDefinition service = context.serviceConfiguration();
        BigDecimal minimum = config.minAmount();
        BigDecimal maximum = config.maxAmount();
        if (service != null) {
            if (service.minimumAmount().compareTo(minimum) > 0) {
                minimum = service.minimumAmount();
            }
            if (service.maximumAmount().compareTo(maximum) < 0) {
                maximum = service.maximumAmount();
            }
        }

        if (context.billAmount().compareTo(minimum) < 0) {
            return FraudCheckResult.reject(RejectReason.BELOW_MINIMUM);
        }
        if (context.billAmount().compareTo(maximum) > 0) {
            return FraudCheckResult.reject(RejectReason.ABOVE_MAXIMUM);
        }
        return FraudCheckResult.pass();
    }
}
