package com.paylink.payment;

/**
 * Persistence port for biller exchanges, callback attempts and re-query attempts. loadHistory must
 * also join wallet ledger rows by paymentId and inquiry exchanges by payment.inquiryId, and include
 * Member 4 notification attempts. All returned entries must retain their persisted timestamps.
 */
public interface PaymentHistoryRepository {
    void recordBillerExchange(BillerExchangeRecord record);
    void recordCallback(CallbackLogRecord record);
    void recordRequery(RequeryAttemptRecord record);
    PaymentHistoryData loadHistory(Payment payment);
}
