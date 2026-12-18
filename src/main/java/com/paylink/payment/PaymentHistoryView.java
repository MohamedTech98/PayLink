package com.paylink.payment;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Complete support-facing payment summary and a merged chronological timeline (US-20). */
public record PaymentHistoryView(
        PaymentSummary payment,
        @JsonProperty("state_history") List<PaymentStateHistoryEntry> stateHistory,
        @JsonProperty("ledger_entries") List<PaymentLedgerEntryView> ledgerEntries,
        @JsonProperty("biller_exchanges") List<BillerExchangeRecord> billerExchanges,
        List<CallbackLogRecord> callbacks,
        @JsonProperty("requery_attempts") List<RequeryAttemptRecord> requeryAttempts,
        @JsonProperty("notification_attempts") List<PaymentNotificationAttemptView> notificationAttempts) {

    public PaymentHistoryView {
        stateHistory = List.copyOf(stateHistory);
        ledgerEntries = List.copyOf(ledgerEntries);
        billerExchanges = List.copyOf(billerExchanges);
        callbacks = List.copyOf(callbacks);
        requeryAttempts = List.copyOf(requeryAttempts);
        notificationAttempts = List.copyOf(notificationAttempts);
    }

    /**
     * Merges each subsystem's history records into one timeline. The persistence adapter must
     * return all collections in full; this method gives the API a single chronological view.
     */
    @JsonProperty("timeline")
    public List<PaymentHistoryItem> timeline() {
        final List<PaymentHistoryItem> items = new ArrayList<>();
        stateHistory.forEach(entry -> items.add(new PaymentHistoryItem(
                entry.occurredAt(), PaymentHistoryItem.Type.STATE_CHANGE, entry)));
        ledgerEntries.forEach(entry -> items.add(new PaymentHistoryItem(
                entry.occurredAt(), PaymentHistoryItem.Type.LEDGER_ENTRY, entry)));
        billerExchanges.forEach(entry -> items.add(new PaymentHistoryItem(
                entry.occurredAt(), PaymentHistoryItem.Type.BILLER_EXCHANGE, entry)));
        callbacks.forEach(entry -> items.add(new PaymentHistoryItem(
                entry.occurredAt(), PaymentHistoryItem.Type.CALLBACK, entry)));
        requeryAttempts.forEach(entry -> items.add(new PaymentHistoryItem(
                entry.occurredAt(), PaymentHistoryItem.Type.REQUERY, entry)));
        notificationAttempts.forEach(entry -> items.add(new PaymentHistoryItem(
                entry.occurredAt(), PaymentHistoryItem.Type.NOTIFICATION_ATTEMPT, entry)));
        items.sort(Comparator.comparing(PaymentHistoryItem::occurredAt));
        return List.copyOf(items);
    }
}
