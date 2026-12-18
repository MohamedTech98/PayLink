package com.paylink.fees.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CommissionJpaRepository extends JpaRepository<CommissionEntity, UUID> {

    boolean existsByPaymentId(UUID paymentId);

    Optional<CommissionEntity> findByPaymentId(UUID paymentId);
}
