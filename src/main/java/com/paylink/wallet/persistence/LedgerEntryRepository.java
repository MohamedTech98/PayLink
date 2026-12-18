package com.paylink.wallet.persistence;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntryEntity, UUID> {

    List<LedgerEntryEntity> findByWalletIdOrderByCreatedAtAsc(UUID walletId);

    @Query("""
            SELECT COALESCE(SUM(
                CASE
                    WHEN e.movementType IN ('TOP_UP', 'RELEASE', 'COMMISSION', 'REFUND') THEN e.amount
                    WHEN e.movementType = 'HOLD' THEN -e.amount
                    ELSE 0
                END
            ), 0)
            FROM LedgerEntryEntity e
            WHERE e.walletId = :walletId
            """)
    BigDecimal sumAvailableBalance(@Param("walletId") UUID walletId);

    @Query("""
            SELECT COALESCE(SUM(
                CASE
                    WHEN e.movementType = 'HOLD' THEN e.amount
                    WHEN e.movementType IN ('CAPTURE', 'RELEASE') THEN -e.amount
                    ELSE 0
                END
            ), 0)
            FROM LedgerEntryEntity e
            WHERE e.walletId = :walletId
            """)
    BigDecimal sumHeldBalance(@Param("walletId") UUID walletId);
}
