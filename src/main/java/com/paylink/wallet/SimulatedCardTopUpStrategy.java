package com.paylink.wallet;

import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class SimulatedCardTopUpStrategy implements TopUpMethodStrategy {

    public static final String METHOD_CODE = "SIMULATED_CARD";

    @Override
    public String methodCode() {
        return METHOD_CODE;
    }

    @Override
    public void validate(final BigDecimal amount, final String reference) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Top-up amount must be greater than zero");
        }
        if (reference == null || reference.isBlank()) {
            throw new IllegalArgumentException("externalReference is required for SIMULATED_CARD top-ups");
        }
    }

    @Override
    public void validate(final BigDecimal amount, final String reference, final UUID processedByAgentId) {
        validate(amount, reference);
        if (processedByAgentId != null) {
            throw new IllegalArgumentException("agentId must be null for SIMULATED_CARD top-ups");
        }
    }
}
