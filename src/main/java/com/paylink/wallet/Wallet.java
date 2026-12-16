package com.paylink.wallet;

import java.math.BigDecimal;
import java.util.List;

public class Wallet {

    public Wallet() {
    }

    public void topUp(final BigDecimal amount, final String reference) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public void hold(final String paymentId, final BigDecimal amount) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public void capture(final String paymentId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public void release(final String paymentId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public BigDecimal availableBalance() {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public BigDecimal heldBalance() {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public List<LedgerEntry> ledger() {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
