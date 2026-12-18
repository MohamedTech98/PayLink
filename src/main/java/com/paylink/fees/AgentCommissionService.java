package com.paylink.fees;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records and credits an agent's commission only after the payment is confirmed Completed.
 * The payment ID is the idempotency key, so duplicate completion events cannot credit twice.
 */
public class AgentCommissionService {
    private final CommissionCalculator calculator;
    private final CommissionStore commissionStore;
    private final AgentWalletCreditPort walletCredit;

    public AgentCommissionService(final CommissionCalculator calculator,
            final CommissionStore commissionStore, final AgentWalletCreditPort walletCredit) {
        this.calculator = Objects.requireNonNull(calculator);
        this.commissionStore = Objects.requireNonNull(commissionStore);
        this.walletCredit = Objects.requireNonNull(walletCredit);
    }

    @Transactional
    public void onPaymentCompleted(final UUID paymentId, final UUID agentId, final BigDecimal finalFee) {
        Objects.requireNonNull(paymentId, "paymentId");
        Objects.requireNonNull(finalFee, "finalFee");
        if (agentId == null || commissionStore.existsForPayment(paymentId)) {
            return;
        }
        final BigDecimal commission = calculator.commissionFor(finalFee);
        final CommissionRecord record = new CommissionRecord(paymentId, agentId, finalFee, commission);
        commissionStore.save(record);
        if (commission.signum() > 0) {
            walletCredit.creditAvailable(agentId, commission, "PAYMENT-COMMISSION-" + paymentId);
        }
    }
}
