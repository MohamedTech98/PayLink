package com.paylink.payment;

public class IllegalPaymentTransitionException extends RuntimeException {

    public IllegalPaymentTransitionException(final String message) {
        super(message);
    }
}
