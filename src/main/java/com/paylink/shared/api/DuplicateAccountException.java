package com.paylink.shared.api;

public class DuplicateAccountException extends RuntimeException {

    public DuplicateAccountException(final String message) {
        super(message);
    }
}
