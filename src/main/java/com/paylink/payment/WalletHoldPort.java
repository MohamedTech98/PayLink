package com.paylink.payment;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Payment-facing contract implemented by Member 1's persistent wallet/hold service.
 * Each operation must join the caller's DB transaction, be idempotent by paymentId, and write
 * ledger + audit rows atomically. Member 2 must not manipulate Wallet balances directly.
 */
public interface WalletHoldPort {
    void placeHold(UUID customerId, UUID paymentId, BigDecimal amount);
    void captureHold(UUID customerId, UUID paymentId);
    void releaseHold(UUID customerId, UUID paymentId);
}
