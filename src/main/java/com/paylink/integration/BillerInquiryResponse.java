package com.paylink.integration;

import java.math.BigDecimal;

public record BillerInquiryResponse(String billerReference, BigDecimal billAmount,
        String currency, String description) {
}
