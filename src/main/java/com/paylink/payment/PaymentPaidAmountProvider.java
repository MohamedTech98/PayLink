package com.paylink.payment;

import com.paylink.fraud.DayWindow;
import com.paylink.fraud.PaidAmountProvider;
import java.math.BigDecimal;
import java.util.Set;

/** Adapts payment persistence to the Fraud Checks module's daily amount query. */
public class PaymentPaidAmountProvider implements PaidAmountProvider {
    private final PaymentRepository payments;

    public PaymentPaidAmountProvider(final PaymentRepository payments) {
        this.payments = payments;
    }

    @Override
    public BigDecimal sumBillAmounts(
            final String accountId, final DayWindow window, final Set<PaymentStatus> statuses) {
        return payments.sumBillAmounts(java.util.UUID.fromString(accountId), window, statuses);
    }
}
