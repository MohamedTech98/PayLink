package com.paylink.fraud;

public record LimitDecision(boolean allowed, RejectReason reason) {
}
