package com.paylink.fees;

import java.math.BigDecimal;
import java.util.UUID;

/** Port to the Accounts & Wallet module; implementation must write a ledger credit. */
@FunctionalInterface
public interface AgentWalletCreditPort {
    void creditAvailable(UUID agentId, BigDecimal amount, String reference);
}
