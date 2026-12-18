package com.paylink.wallet.api;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;

public record TopUpRequest(
        @NotNull @DecimalMin("0.01") BigDecimal amount,
        @NotBlank String source,
        String externalReference,
        UUID agentId) {
}
