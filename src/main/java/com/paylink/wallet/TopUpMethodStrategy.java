package com.paylink.wallet;

import java.math.BigDecimal;
import java.util.UUID;

public interface TopUpMethodStrategy {

    String methodCode();

    void validate(BigDecimal amount, String reference);

    default void validate(final BigDecimal amount, final String reference, final UUID processedByAgentId) {
        validate(amount, reference);
    }
}
