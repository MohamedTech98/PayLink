package com.paylink.fraud;

import com.paylink.payment.PaymentStatus;
import java.math.BigDecimal;
import java.util.Set;

/**
 * Source of the historical daily total. It will be implemented on top of the Payment
 * persistence, so no balance information is duplicated in the fraud module.
 */
public interface PaidAmountProvider {

    /**
     * Sum of the bill amounts (without fees) of the account's payments created inside the window
     * whose status is one of the given statuses. Returns zero when there are none.
     */
    BigDecimal sumBillAmounts(String accountId, DayWindow window, Set<PaymentStatus> statuses);
}
