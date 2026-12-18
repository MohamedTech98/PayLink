package com.paylink.fees;

import java.math.BigDecimal;
import java.util.UUID;

public record CommissionRecord(UUID paymentId, UUID agentId, BigDecimal feeAmount,
        BigDecimal commissionAmount) {
}
