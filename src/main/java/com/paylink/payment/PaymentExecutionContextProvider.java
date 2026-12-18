package com.paylink.payment;

import java.util.UUID;

/** Member 1 adapter: loads the authenticated customer's verification and account-block status. */
@FunctionalInterface
public interface PaymentExecutionContextProvider {
    PaymentExecutionContext loadForPayment(UUID customerId);
}
