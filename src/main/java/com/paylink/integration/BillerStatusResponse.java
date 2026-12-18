package com.paylink.integration;

public record BillerStatusResponse(String paymentReference, Status status, String providerMessage) {
    public enum Status { SUCCESS, FAILED, PENDING, UNKNOWN }
}
