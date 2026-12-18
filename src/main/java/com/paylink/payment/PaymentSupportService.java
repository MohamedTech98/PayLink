package com.paylink.payment;

/** Support-facing payment search and timeline query. Role enforcement belongs in the API/security layer. */
public class PaymentSupportService {
    private final PaymentRepository payments;
    private final PaymentHistoryRepository history;

    public PaymentSupportService(
            final PaymentRepository payments, final PaymentHistoryRepository history) {
        this.payments = payments;
        this.history = history;
    }

    public PaymentHistoryView findByPaymentReference(final String paymentReference) {
        final Payment payment = payments.findByReference(paymentReference)
                .orElseThrow(() -> new PaymentRequestException(
                        "PAYMENT_NOT_FOUND", 404, "Payment reference was not found"));
        final PaymentHistoryData records = history.loadHistory(payment);
        return new PaymentHistoryView(PaymentSummary.from(payment), records.stateHistory(),
                records.ledgerEntries(), records.billerExchanges(), records.callbacks(),
                records.requeryAttempts(), records.notificationAttempts());
    }
}
