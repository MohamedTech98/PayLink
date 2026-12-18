package com.paylink.payment;

import java.util.Set;

public interface PaymentState {

    Set<PaymentStatus> allowedTransitions();
}
