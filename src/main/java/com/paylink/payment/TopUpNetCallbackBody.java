package com.paylink.payment;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;

public record TopUpNetCallbackBody(
        @JsonProperty("payment_reference") @NotBlank String paymentReference,
        @NotBlank String status,
        String message) {
}
