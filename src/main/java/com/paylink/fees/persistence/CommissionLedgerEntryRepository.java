package com.paylink.fees.persistence;

import com.paylink.wallet.persistence.LedgerEntryEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Separate query view over the shared ledger entity; it does not change Member 1's repository. */
public interface CommissionLedgerEntryRepository extends JpaRepository<LedgerEntryEntity, UUID> {

    boolean existsByCommissionId(UUID commissionId);
}
