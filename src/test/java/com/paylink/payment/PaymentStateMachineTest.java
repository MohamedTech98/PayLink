package com.paylink.payment;

import static com.paylink.payment.PaymentStatus.COMPLETED;
import static com.paylink.payment.PaymentStatus.FAILED;
import static com.paylink.payment.PaymentStatus.FUNDS_HELD;
import static com.paylink.payment.PaymentStatus.INITIATED;
import static com.paylink.payment.PaymentStatus.REFUNDED;
import static com.paylink.payment.PaymentStatus.REJECTED;
import static com.paylink.payment.PaymentStatus.SENT_TO_BILLER;
import static com.paylink.payment.PaymentStatus.UNKNOWN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Coded test cases of docs/testing/PayLink_Test_Cases.md.
 * Credits: test case templates and the Arrange-Act-Assert / Given-When-Then mapping come from
 * Lab 6 (Software Testing, Advanced Software Engineering); the oracle is the PayLink project brief.
 */
class PaymentStateMachineTest {

    private record Pair(PaymentStatus from, PaymentStatus to) {
    }

    /** SM-1 to SM-9: brief section 2.5, in table order. */
    private static final List<Pair> ALLOWED = List.of(
            new Pair(INITIATED, FUNDS_HELD), new Pair(INITIATED, REJECTED),
            new Pair(FUNDS_HELD, SENT_TO_BILLER), new Pair(SENT_TO_BILLER, COMPLETED),
            new Pair(SENT_TO_BILLER, FAILED), new Pair(SENT_TO_BILLER, UNKNOWN),
            new Pair(UNKNOWN, COMPLETED), new Pair(UNKNOWN, FAILED), new Pair(FAILED, REFUNDED));

    /** The eight pairs named in TC-59. */
    private static final List<Pair> LISTED_ILLEGAL = List.of(
            new Pair(INITIATED, COMPLETED), new Pair(FUNDS_HELD, COMPLETED),
            new Pair(SENT_TO_BILLER, REFUNDED), new Pair(COMPLETED, FAILED),
            new Pair(COMPLETED, REFUNDED), new Pair(UNKNOWN, REFUNDED),
            new Pair(REJECTED, FUNDS_HELD), new Pair(REFUNDED, COMPLETED));

    static Stream<Pair> allowed() {
        return ALLOWED.stream();
    }

    static Stream<Pair> listedIllegal() {
        return LISTED_ILLEGAL.stream();
    }

    static Stream<Arguments> allSixtyFourPairs() {
        return Arrays.stream(PaymentStatus.values()).flatMap(from -> Arrays.stream(PaymentStatus.values())
                .map(to -> Arguments.of(from, to, ALLOWED.contains(new Pair(from, to)))));
    }

    @ParameterizedTest(name = "TC-58 {0}")
    @MethodSource("allowed")
    @DisplayName("TC-58 | SM-1 to SM-9, FR-11 | boundary: exactly the 9 transitions of section 2.5 | all succeed")
    void tc58_everyAllowedTransitionSucceeds(final Pair pair) {
        assertThat(PaymentStateMachine.isAllowed(pair.from(), pair.to())).isTrue();
        assertThatCode(() -> PaymentStateMachine.requireAllowed(pair.from(), pair.to()))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "TC-59 {0}")
    @MethodSource("listedIllegal")
    @DisplayName("TC-59 | FR-11 | boundary: 8 illegal pairs incl. Unknown to Refunded and the final states | refused")
    void tc59_listedIllegalTransitionsAreRefused(final Pair pair) {
        assertThat(PaymentStateMachine.isAllowed(pair.from(), pair.to())).isFalse();
        assertThatThrownBy(() -> PaymentStateMachine.requireAllowed(pair.from(), pair.to()))
                .isInstanceOf(IllegalPaymentTransitionException.class)
                .hasMessageContaining(pair.from().name())
                .hasMessageContaining(pair.to().name());
    }

    @ParameterizedTest(name = "TC-59b {0} -> {1} allowed={2}")
    @MethodSource("allSixtyFourPairs")
    @DisplayName("TC-59 (complete) | FR-11 | boundary: all 64 pairs of 8 states, 9 allowed and 55 refused")
    void tc59b_onlyTheNineAllowedPairsPassAmongAllSixtyFour(
            final PaymentStatus from, final PaymentStatus to, final boolean expected) {
        assertThat(PaymentStateMachine.isAllowed(from, to)).isEqualTo(expected);
    }
}
