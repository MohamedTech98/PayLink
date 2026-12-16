package com.paylink.payment;

public final class PaymentStateMachine {

    private PaymentStateMachine() {
    }

    public static boolean isAllowed(final PaymentStatus from, final PaymentStatus to) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public static void requireAllowed(final PaymentStatus from, final PaymentStatus to) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
