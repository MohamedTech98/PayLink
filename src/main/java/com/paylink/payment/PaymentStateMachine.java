package com.paylink.payment;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

public final class PaymentStateMachine {

    private static final Map<PaymentStatus, PaymentState> STATES = buildStates();

    private PaymentStateMachine() {
    }

    public static boolean isAllowed(final PaymentStatus from, final PaymentStatus to) {
        if (from == null || to == null) {
            return false;
        }
        final PaymentState state = STATES.get(from);
        if (state == null) {
            return false;
        }
        return state.allowedTransitions().contains(to);
    }

    public static void requireAllowed(final PaymentStatus from, final PaymentStatus to) {
        if (!isAllowed(from, to)) {
            throw new IllegalPaymentTransitionException(
                    "Illegal payment transition from " + from + " to " + to);
        }
    }

    private static Map<PaymentStatus, PaymentState> buildStates() {
        final Map<PaymentStatus, PaymentState> map = new EnumMap<>(PaymentStatus.class);
        map.put(PaymentStatus.INITIATED, () -> Set.of(PaymentStatus.FUNDS_HELD, PaymentStatus.REJECTED));
        map.put(PaymentStatus.FUNDS_HELD, () -> Set.of(PaymentStatus.SENT_TO_BILLER));
        map.put(PaymentStatus.SENT_TO_BILLER, () -> Set.of(
                PaymentStatus.COMPLETED, PaymentStatus.FAILED, PaymentStatus.UNKNOWN));
        map.put(PaymentStatus.UNKNOWN, () -> Set.of(PaymentStatus.COMPLETED, PaymentStatus.FAILED));
        map.put(PaymentStatus.FAILED, () -> Set.of(PaymentStatus.REFUNDED));
        map.put(PaymentStatus.COMPLETED, Set::of);
        map.put(PaymentStatus.REJECTED, Set::of);
        map.put(PaymentStatus.REFUNDED, Set::of);
        return map;
    }
}
