package com.paylink.fraud;

import java.time.Instant;

public record VelocityDecision(boolean allowed, Instant blockedUntil) {
}
