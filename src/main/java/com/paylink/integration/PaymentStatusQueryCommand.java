package com.paylink.integration;

import java.util.function.Consumer;

/** Command object representing one scheduled query for an uncertain payment. */
public final class PaymentStatusQueryCommand implements Runnable {
    private final BillerPort biller;
    private final String paymentReference;
    private final Consumer<BillerStatusResponse> resultHandler;

    public PaymentStatusQueryCommand(final BillerPort biller, final String paymentReference,
            final Consumer<BillerStatusResponse> resultHandler) {
        this.biller = biller;
        this.paymentReference = paymentReference;
        this.resultHandler = resultHandler;
    }

    @Override
    public void run() {
        BillerStatusResponse result;
        try {
            result = biller.queryStatus(paymentReference);
        } catch (RuntimeException exception) {
            // A failed or timed-out query must not be swallowed by the executor: report it as UNKNOWN.
            final String failureType = failureType(exception);
            result = new BillerStatusResponse(paymentReference, BillerStatusResponse.Status.UNKNOWN,
                    "Status query failed [" + failureType + "]: " + exception.getMessage());
        }
        resultHandler.accept(result);
    }

    private static String failureType(final RuntimeException exception) {
        if (exception instanceof BillerIntegrationException integrationException) {
            return integrationException.failureType().name();
        }
        return "UNKNOWN_OUTCOME";
    }
}
