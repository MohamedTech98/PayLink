package com.paylink.fraud;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Coded test cases of docs/testing/PayLink_Test_Cases.md.
 * Credits: test case templates and the Arrange-Act-Assert / Given-When-Then mapping come from
 * Lab 6 (Software Testing, Advanced Software Engineering); the oracle is the PayLink project brief.
 */
/** Time is controlled by the test (no sleeping). AMB-06: sliding 60-second window, every attempt counts. */
class VelocityRuleTest {

    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
    private final VelocityRule rule = new VelocityRule(5, Duration.ofSeconds(60), Duration.ofMinutes(10));

    private Instant at(final long seconds) {
        return T0.plusSeconds(seconds);
    }

    private void fiveAttempts(final String account) {
        for (int i = 0; i < 5; i++) {
            assertThat(rule.evaluate(account, at(i * 10L)).allowed()).as("attempt %d", i + 1).isTrue();
        }
    }

    @Test
    @DisplayName("TC-51 | BR-08 | boundary: the 5th attempt is the last allowed | all five accepted")
    void tc51_fiveAttemptsWithinSixtySecondsAreAccepted() {
        fiveAttempts("acc-1");
    }

    @Test
    @DisplayName("TC-52 | BR-08, FR-19 | boundary: the 6th attempt | rejected, blocked for 10 minutes")
    void tc52_sixthAttemptIsRejectedAndTheAccountIsBlockedForTenMinutes() {
        fiveAttempts("acc-1");

        final VelocityDecision sixth = rule.evaluate("acc-1", at(50));

        assertThat(sixth.allowed()).isFalse();
        assertThat(sixth.blockedUntil()).isEqualTo(at(50).plus(Duration.ofMinutes(10)));
    }

    @Test
    @DisplayName("TC-53 | BR-08, FR-19 | boundary: 9 min 59 s inside, 10 min 01 s outside | rejected then accepted")
    void tc53_theBlockEndsAfterTenMinutes() {
        fiveAttempts("acc-1");
        rule.evaluate("acc-1", at(50));
        final Instant blockStart = at(50);

        final VelocityDecision inside = rule.evaluate("acc-1", blockStart.plusSeconds(9 * 60 + 59));
        final VelocityDecision outside = rule.evaluate("acc-1", blockStart.plusSeconds(10 * 60 + 1));

        assertThat(inside.allowed()).isFalse();
        assertThat(outside.allowed()).isTrue();
    }

    @Test
    @DisplayName("TC-54 | BR-08, AMB-06 | boundary: 6th attempt at 61 s, first attempt left the window | accepted")
    void tc54_theWindowSlides() {
        fiveAttempts("acc-1");

        final VelocityDecision sixth = rule.evaluate("acc-1", at(61));

        assertThat(sixth.allowed()).isTrue();
    }
}
