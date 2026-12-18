package com.paylink.fees.persistence;

import com.paylink.fees.CommissionRecord;
import com.paylink.fees.CommissionStore;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JpaCommissionStore implements CommissionStore {

    private final CommissionJpaRepository commissions;

    public JpaCommissionStore(final CommissionJpaRepository commissions) {
        this.commissions = commissions;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsForPayment(final UUID paymentId) {
        return commissions.existsByPaymentId(paymentId);
    }

    @Override
    @Transactional
    public void save(final CommissionRecord record) {
        if (commissions.existsByPaymentId(record.paymentId())) {
            return;
        }
        final Instant now = Instant.now();
        commissions.saveAndFlush(new CommissionEntity(
                UUID.randomUUID(), record.paymentId(), record.agentId(), record.commissionAmount(), now));
    }
}
