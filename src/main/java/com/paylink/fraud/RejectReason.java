package com.paylink.fraud;

public enum RejectReason {
    BELOW_MINIMUM,
    ABOVE_MAXIMUM,
    DAILY_LIMIT_EXCEEDED,
    ACCOUNT_BLOCKED,
    VELOCITY_EXCEEDED
}
