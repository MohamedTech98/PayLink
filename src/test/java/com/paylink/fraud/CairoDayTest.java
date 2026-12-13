package com.paylink.fraud;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Coded test cases of docs/testing/PayLink_Test_Cases.md.
 * Credits: test case templates and the Arrange-Act-Assert / Given-When-Then mapping come from
 * Lab 6 (Software Testing, Advanced Software Engineering); the oracle is the PayLink project brief.
 */
class CairoDayTest {

    @Test
    @DisplayName("TC-50 | BR-01, AMB-01 | boundary: midnight Cairo | 23:59 and 00:01 are different days")
    void tc50_paymentsBeforeAndAfterCairoMidnightCountInDifferentDays() {
        // Given winter time in Cairo (UTC+2): 23:59 Cairo = 21:59 UTC, 00:01 Cairo = 22:01 UTC
        final Instant at2359 = Instant.parse("2026-12-01T21:59:00Z");
        final Instant at0001 = Instant.parse("2026-12-01T22:01:00Z");
        // When the Cairo day of each payment is found
        final DayWindow first = CairoDay.windowContaining(at2359);
        final DayWindow second = CairoDay.windowContaining(at0001);
        // Then they are two consecutive days: the first ends exactly where the second starts
        assertThat(first).isNotEqualTo(second);
        assertThat(first.endExclusive()).isEqualTo(second.startInclusive());
        assertThat(second.startInclusive()).isEqualTo(Instant.parse("2026-12-01T22:00:00Z"));
    }

    @Test
    @DisplayName("TC-50 (variant) | AMB-01 | boundary: summer time UTC+3 | window follows daylight saving")
    void tc50b_theDayFollowsCairoDaylightSavingTime() {
        final DayWindow window = CairoDay.windowContaining(Instant.parse("2026-07-01T20:30:00Z"));

        assertThat(window.startInclusive()).isEqualTo(Instant.parse("2026-06-30T21:00:00Z"));
        assertThat(window.endExclusive()).isEqualTo(Instant.parse("2026-07-01T21:00:00Z"));
    }
}
