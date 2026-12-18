package com.paylink.payment;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Read-only projection of Member 1's persistent wallet ledger row for support history. */
public record PaymentLedgerEntryView(
        @JsonProperty("ledger_entry_id") UUID ledgerEntryId,
        @JsonProperty("movement_type") String movementType,
        String direction,
        String bucket,
        @JsonProperty("amount") BigDecimal amount,
        String currency,
        String reason,
        @JsonProperty("occurred_at") Instant occurredAt) {
}
