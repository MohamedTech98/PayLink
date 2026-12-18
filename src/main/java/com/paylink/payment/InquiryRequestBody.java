package com.paylink.payment;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.Map;

public record InquiryRequestBody(
        @JsonProperty("biller_code") @NotBlank String billerCode,
        @JsonProperty("service_code") @NotBlank String serviceCode,
        @JsonProperty("customer_reference") @NotBlank String customerReference,
        @NotNull Map<String, String> inputs,
        @JsonProperty("requested_amount") BigDecimal requestedAmount,
        @JsonProperty("customer_id") java.util.UUID customerId,
        @JsonProperty("customer_consent") Boolean customerConsent) {
}
