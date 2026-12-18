package com.paylink.integration;

/** Stable domain-facing contract; protocol-specific details stay inside adapters. */
public interface BillerPort {
    BillerInquiryResponse inquire(BillerInquiryRequest request);
    BillerPaymentResponse pay(BillerPaymentRequest request);
    BillerStatusResponse queryStatus(String paymentReference);
    String billerCode();
}
