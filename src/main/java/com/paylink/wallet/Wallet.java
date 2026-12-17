package com.paylink.wallet;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Wallet {

    private enum HoldState {
        ACTIVE,
        CAPTURED,
        RELEASED
    }

    private record HoldRecord(BigDecimal amount, HoldState state) {
    }

    private final List<LedgerEntry> entries = new ArrayList<>();
    private final Map<String, HoldRecord> holdsByPaymentId = new HashMap<>();

    public Wallet() {
    }

    public synchronized void topUp(final BigDecimal amount, final String reference) {
        validatePositiveAmount(amount);
        if (reference == null || reference.isBlank()) {
            throw new IllegalArgumentException("reference must not be blank");
        }
        entries.add(new LedgerEntry(LedgerEntryType.TOP_UP, scale(amount)));
    }

    public synchronized void hold(final String paymentId, final BigDecimal amount) {
        validatePaymentId(paymentId);
        validatePositiveAmount(amount);
        if (holdsByPaymentId.containsKey(paymentId)) {
            throw new IllegalStateException("Hold already exists for payment: " + paymentId);
        }
        final BigDecimal scaledAmount = scale(amount);
        if (availableBalance().compareTo(scaledAmount) < 0) {
            throw new InsufficientFundsException("Insufficient available balance for hold on payment: " + paymentId);
        }
        holdsByPaymentId.put(paymentId, new HoldRecord(scaledAmount, HoldState.ACTIVE));
        entries.add(new LedgerEntry(LedgerEntryType.HOLD, scaledAmount));
    }

    public synchronized void capture(final String paymentId) {
        validatePaymentId(paymentId);
        final HoldRecord hold = holdsByPaymentId.get(paymentId);
        if (hold == null || hold.state() != HoldState.ACTIVE) {
            throw new IllegalStateException("No active hold found for payment: " + paymentId);
        }
        holdsByPaymentId.put(paymentId, new HoldRecord(hold.amount(), HoldState.CAPTURED));
        entries.add(new LedgerEntry(LedgerEntryType.CAPTURE, hold.amount()));
    }

    public synchronized void release(final String paymentId) {
        validatePaymentId(paymentId);
        final HoldRecord hold = holdsByPaymentId.get(paymentId);
        if (hold == null) {
            throw new IllegalStateException("No hold found for payment: " + paymentId);
        }
        if (hold.state() == HoldState.RELEASED) {
            return;
        }
        if (hold.state() != HoldState.ACTIVE) {
            throw new IllegalStateException("Cannot release non-active hold for payment: " + paymentId);
        }
        holdsByPaymentId.put(paymentId, new HoldRecord(hold.amount(), HoldState.RELEASED));
        entries.add(new LedgerEntry(LedgerEntryType.RELEASE, hold.amount()));
    }

    public synchronized BigDecimal availableBalance() {
        BigDecimal balance = BigDecimal.ZERO;
        for (final LedgerEntry entry : entries) {
            if (entry.type() == LedgerEntryType.TOP_UP || entry.type() == LedgerEntryType.RELEASE) {
                balance = balance.add(entry.amount());
            } else if (entry.type() == LedgerEntryType.HOLD) {
                balance = balance.subtract(entry.amount());
            }
        }
        return scale(balance);
    }

    public synchronized BigDecimal heldBalance() {
        BigDecimal balance = BigDecimal.ZERO;
        for (final LedgerEntry entry : entries) {
            if (entry.type() == LedgerEntryType.HOLD) {
                balance = balance.add(entry.amount());
            } else if (entry.type() == LedgerEntryType.CAPTURE || entry.type() == LedgerEntryType.RELEASE) {
                balance = balance.subtract(entry.amount());
            }
        }
        return scale(balance);
    }

    public synchronized List<LedgerEntry> ledger() {
        return List.copyOf(entries);
    }

    private static void validatePositiveAmount(final BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("amount must be greater than zero");
        }
    }

    private static void validatePaymentId(final String paymentId) {
        if (paymentId == null || paymentId.isBlank()) {
            throw new IllegalArgumentException("paymentId must not be blank");
        }
    }

    private static BigDecimal scale(final BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
