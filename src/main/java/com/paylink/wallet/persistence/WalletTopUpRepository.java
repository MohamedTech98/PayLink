package com.paylink.wallet.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WalletTopUpRepository extends JpaRepository<WalletTopUpEntity, UUID> {
}
