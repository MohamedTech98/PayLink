package com.paylink.payment;

import java.time.Clock;

/** Entry point for Member 3's TopUpNet webhook adapter/controller. */
public class PaymentCallbackService {
    private final PaymentTransactionService transactions;
    private final PaymentResolutionService resolutions;
    private final Clock clock;

    public PaymentCallbackService(
            final PaymentTransactionService transactions,
            final PaymentResolutionService resolutions,
            final Clock clock) {
        this.transactions = transactions;
        this.resolutions = resolutions;
        this.clock = clock;
    }

    public CallbackHandlingResult handleTopUpNetCallback(final TopUpNetCallback callback) {
        final CallbackHandlingResult result = transactions.applyCallback(callback, clock.instant());
        if (result == CallbackHandlingResult.LATE_CALLBACK_IGNORED) {
            resolutions.scheduleIfUnknown(callback.paymentReference());
        }
        return result;
    }
}
