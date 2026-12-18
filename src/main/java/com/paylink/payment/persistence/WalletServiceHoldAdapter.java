package com.paylink.payment.persistence;

import com.paylink.payment.WalletHoldPort;
import com.paylink.wallet.WalletService;
import com.paylink.wallet.persistence.HoldEntity;
import com.paylink.wallet.persistence.HoldRepository;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Member 2 adapter that delegates payment holds to Member 1's transactional WalletService. */
@Component
public class WalletServiceHoldAdapter implements WalletHoldPort {

    private final WalletService wallets;
    private final HoldRepository holds;

    public WalletServiceHoldAdapter(final WalletService wallets, final HoldRepository holds) {
        this.wallets = wallets;
        this.holds = holds;
    }

    @Override
    @Transactional
    public void placeHold(final UUID customerId, final UUID paymentId, final BigDecimal amount) {
        final HoldEntity existing = holds.findByPaymentId(paymentId).orElse(null);
        if (existing != null) {
            if ("ACTIVE".equals(existing.getStatus())
                    && existing.getAmount().compareTo(amount) == 0) {
                return;
            }
            throw new IllegalStateException("Payment already has a non-matching or final wallet hold");
        }
        wallets.placeHold(customerId, paymentId, amount);
    }

    @Override
    @Transactional
    public void captureHold(final UUID customerId, final UUID paymentId) {
        final HoldEntity hold = holds.findByPaymentId(paymentId)
                .orElseThrow(() -> new IllegalStateException("No wallet hold exists for payment " + paymentId));
        if ("CAPTURED".equals(hold.getStatus())) {
            return;
        }
        if (!"ACTIVE".equals(hold.getStatus())) {
            throw new IllegalStateException("Cannot capture hold in status " + hold.getStatus());
        }
        wallets.captureHold(customerId, paymentId);
    }

    @Override
    @Transactional
    public void releaseHold(final UUID customerId, final UUID paymentId) {
        final HoldEntity hold = holds.findByPaymentId(paymentId)
                .orElseThrow(() -> new IllegalStateException("No wallet hold exists for payment " + paymentId));
        if ("RELEASED".equals(hold.getStatus())) {
            return;
        }
        if (!"ACTIVE".equals(hold.getStatus())) {
            throw new IllegalStateException("Cannot release hold in status " + hold.getStatus());
        }
        wallets.releaseHold(customerId, paymentId);
    }
}
