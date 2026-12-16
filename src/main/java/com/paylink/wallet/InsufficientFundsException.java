package com.paylink.wallet;

public class InsufficientFundsException extends RuntimeException {

    public InsufficientFundsException(final String message) {
        super(message);
    }
}
