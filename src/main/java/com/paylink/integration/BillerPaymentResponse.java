package com.paylink.integration;

public record BillerPaymentResponse(String paymentReference, Outcome outcome, String providerMessage) {
    public enum Outcome { SUCCESS, ACCEPTED, FAILED }
}
