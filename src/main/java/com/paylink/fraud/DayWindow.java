package com.paylink.fraud;

import java.time.Instant;

public record DayWindow(Instant startInclusive, Instant endExclusive) {
}
