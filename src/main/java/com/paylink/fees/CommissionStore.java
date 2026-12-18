package com.paylink.fees;

import java.util.UUID;

/** Persistence port implemented by the shared database module. */
public interface CommissionStore {
    boolean existsForPayment(UUID paymentId);
    void save(CommissionRecord record);
}
