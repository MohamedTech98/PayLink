package com.paylink.wallet;

import java.math.BigDecimal;
import java.util.UUID;

public record WalletBalanceSnapshot(
        UUID walletId,
        UUID userId,
        String currency,
        BigDecimal availableBalance,
        BigDecimal heldBalance) {
}
