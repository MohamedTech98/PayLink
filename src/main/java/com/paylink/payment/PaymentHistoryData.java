package com.paylink.payment;

import java.util.List;

/** Persisted history collections loaded by Member 1/4 adapters for a payment. */
public record PaymentHistoryData(
        List<PaymentStateHistoryEntry> stateHistory,
        List<PaymentLedgerEntryView> ledgerEntries,
        List<BillerExchangeRecord> billerExchanges,
        List<CallbackLogRecord> callbacks,
        List<RequeryAttemptRecord> requeryAttempts,
        List<PaymentNotificationAttemptView> notificationAttempts) {

    public PaymentHistoryData {
        stateHistory = List.copyOf(stateHistory);
        ledgerEntries = List.copyOf(ledgerEntries);
        billerExchanges = List.copyOf(billerExchanges);
        callbacks = List.copyOf(callbacks);
        requeryAttempts = List.copyOf(requeryAttempts);
        notificationAttempts = List.copyOf(notificationAttempts);
    }
}
