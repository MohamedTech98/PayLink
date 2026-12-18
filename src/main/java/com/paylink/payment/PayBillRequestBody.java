package com.paylink.payment;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;

public record PayBillRequestBody(
        @JsonProperty("inquiry_id") @NotNull UUID inquiryId,
        @JsonProperty("expected_total") @NotNull BigDecimal expectedTotal,
        @JsonProperty("customer_id") UUID customerId,
        @JsonProperty("customer_consent") Boolean customerConsent) {
}
