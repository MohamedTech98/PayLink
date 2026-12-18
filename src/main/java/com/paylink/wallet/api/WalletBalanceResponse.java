package com.paylink.wallet.api;

import com.paylink.wallet.WalletBalanceSnapshot;
import java.math.BigDecimal;
import java.util.UUID;

public record WalletBalanceResponse(
        UUID walletId,
        UUID userId,
        String currency,
        BigDecimal availableBalance,
        BigDecimal heldBalance) {

    public static WalletBalanceResponse from(final WalletBalanceSnapshot snapshot) {
        return new WalletBalanceResponse(
                snapshot.walletId(),
                snapshot.userId(),
                snapshot.currency(),
                snapshot.availableBalance(),
                snapshot.heldBalance());
    }
}
