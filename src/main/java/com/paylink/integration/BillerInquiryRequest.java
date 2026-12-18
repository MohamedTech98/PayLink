package com.paylink.integration;

import java.util.Map;

public record BillerInquiryRequest(String customerReference, Map<String, String> inputs) {
    public BillerInquiryRequest {
        inputs = Map.copyOf(inputs);
    }
}
