package com.paylink.refunds.persistence;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RefundRepository extends JpaRepository<RefundEntity, UUID> {

    boolean existsByPaymentIdAndStatusIn(UUID paymentId, Collection<String> statuses);

    List<RefundEntity> findByRequestedByOrderByCreatedAtDesc(UUID requestedBy);

    List<RefundEntity> findAllByOrderByCreatedAtDesc();
}
