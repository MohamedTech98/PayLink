package com.paylink.fraud;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

public final class CairoDay {

    private static final ZoneId CAIRO_ZONE = ZoneId.of("Africa/Cairo");

    private CairoDay() {
    }

    public static DayWindow windowContaining(final Instant instant) {
        if (instant == null) {
            throw new IllegalArgumentException("instant must not be null");
        }
        final LocalDate cairoDate = instant.atZone(CAIRO_ZONE).toLocalDate();
        final Instant startInclusive = cairoDate.atStartOfDay(CAIRO_ZONE).toInstant();
        final Instant endExclusive = cairoDate.plusDays(1).atStartOfDay(CAIRO_ZONE).toInstant();
        return new DayWindow(startInclusive, endExclusive);
    }
}
