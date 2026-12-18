package com.paylink.payment;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Customer-facing result of a successful bill inquiry. */
public record BillInquiryResult(
        @JsonProperty("inquiry_id") UUID inquiryId,
        @JsonProperty("biller_code") String billerCode,
        @JsonProperty("service_code") String serviceCode,
        @JsonProperty("bill_amount") BigDecimal billAmount,
        @JsonProperty("fee_amount") BigDecimal feeAmount,
        @JsonProperty("total_amount") BigDecimal totalAmount,
        String currency,
        String description,
        @JsonProperty("created_at") Instant createdAt) {

    public static BillInquiryResult from(final PaymentInquiry inquiry) {
        return new BillInquiryResult(inquiry.id(), inquiry.billerCode(), inquiry.serviceCode(),
                inquiry.billAmount(), inquiry.feeAmount(), inquiry.totalAmount(), inquiry.currency(),
                inquiry.description(), inquiry.createdAt());
    }
}
