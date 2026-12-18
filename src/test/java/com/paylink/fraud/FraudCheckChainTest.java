package com.paylink.fraud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.paylink.accounts.VerificationLevel;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests the order and short-circuit behaviour of the chain with small test handlers.
 * The real handlers are tested separately.
 */
class FraudCheckChainTest {

    private static final FraudCheckContext CONTEXT = new FraudCheckContext(
            "account-1",
            VerificationLevel.BASIC,
            new BigDecimal("100.00"),
            false,
            null,
            Instant.parse("2026-01-01T10:00:00Z"));

    private final List<String> calls = new ArrayList<>();

    private FraudCheckHandler passing(final String name) {
        return context -> {
            calls.add(name);
            return FraudCheckResult.pass();
        };
    }

    private FraudCheckHandler rejecting(final String name, final RejectReason reason) {
        return context -> {
            calls.add(name);
            return FraudCheckResult.reject(reason);
        };
    }

    @Test
    @DisplayName("An empty chain passes")
    void emptyChainPasses() {
        final FraudCheckResult result = new FraudCheckChain(List.of()).check(CONTEXT);

        assertThat(result.passed()).isTrue();
        assertThat(result.reason()).isNull();
    }

    @Test
    @DisplayName("The chain passes only when every handler passes, and runs them in order")
    void allHandlersPassInOrder() {
        final FraudCheckChain chain = new FraudCheckChain(
                List.of(passing("first"), passing("second"), passing("third")));

        final FraudCheckResult result = chain.check(CONTEXT);

        assertThat(result.passed()).isTrue();
        assertThat(calls).containsExactly("first", "second", "third");
    }

    @Test
    @DisplayName("The chain returns the reason of the rejecting handler")
    void rejectionReasonIsReturned() {
        final FraudCheckChain chain = new FraudCheckChain(
                List.of(passing("first"), rejecting("second", RejectReason.DAILY_LIMIT_EXCEEDED)));

        final FraudCheckResult result = chain.check(CONTEXT);

        assertThat(result.passed()).isFalse();
        assertThat(result.reason()).isEqualTo(RejectReason.DAILY_LIMIT_EXCEEDED);
    }

    @Test
    @DisplayName("The chain stops immediately after a rejection")
    void laterHandlersAreNotCalledAfterRejection() {
        final FraudCheckChain chain = new FraudCheckChain(List.of(
                passing("first"),
                rejecting("second", RejectReason.BELOW_MINIMUM),
                passing("third")));

        chain.check(CONTEXT);

        assertThat(calls).containsExactly("first", "second");
    }

    @Test
    @DisplayName("When several handlers would reject, the first rejection wins")
    void firstRejectionWins() {
        final FraudCheckChain chain = new FraudCheckChain(List.of(
                rejecting("first", RejectReason.ABOVE_MAXIMUM),
                rejecting("second", RejectReason.DAILY_LIMIT_EXCEEDED)));

        final FraudCheckResult result = chain.check(CONTEXT);

        assertThat(result.reason()).isEqualTo(RejectReason.ABOVE_MAXIMUM);
        assertThat(calls).containsExactly("first");
    }

    @Test
    @DisplayName("Every handler receives the same context")
    void handlersReceiveTheContext() {
        final List<FraudCheckContext> received = new ArrayList<>();
        final FraudCheckHandler recorder = context -> {
            received.add(context);
            return FraudCheckResult.pass();
        };

        new FraudCheckChain(List.of(recorder, recorder)).check(CONTEXT);

        assertThat(received).containsExactly(CONTEXT, CONTEXT);
    }

    @Test
    @DisplayName("A rejection without a reason is not allowed")
    void rejectionNeedsAReason() {
        assertThatThrownBy(() -> FraudCheckResult.reject(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("A passed result cannot carry a reason")
    void passedResultHasNoReason() {
        assertThatThrownBy(() -> new FraudCheckResult(true, RejectReason.ACCOUNT_BLOCKED))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("A rejected result cannot be built without a reason")
    void rejectedResultNeedsAReason() {
        assertThatThrownBy(() -> new FraudCheckResult(false, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("The factory methods build valid results")
    void factoriesBuildValidResults() {
        assertThat(FraudCheckResult.pass().passed()).isTrue();
        assertThat(FraudCheckResult.pass().reason()).isNull();
        assertThat(FraudCheckResult.reject(RejectReason.ACCOUNT_BLOCKED).passed()).isFalse();
        assertThat(FraudCheckResult.reject(RejectReason.ACCOUNT_BLOCKED).reason())
                .isEqualTo(RejectReason.ACCOUNT_BLOCKED);
    }
}
