package com.paylink.payment;

/** A request-level failure with the stable PayLink API error code and HTTP status. */
public class PaymentRequestException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final String code;
    private final int httpStatus;

    public PaymentRequestException(final String code, final int httpStatus, final String message) {
        super(message);
        this.code = code;
        this.httpStatus = httpStatus;
    }

    public PaymentRequestException(
            final String code, final int httpStatus, final String message, final Throwable cause) {
        super(message, cause);
        this.code = code;
        this.httpStatus = httpStatus;
    }

    public String code() {
        return code;
    }

    public int httpStatus() {
        return httpStatus;
    }
}
