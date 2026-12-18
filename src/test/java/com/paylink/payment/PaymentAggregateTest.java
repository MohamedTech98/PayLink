package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.paylink.fees.ServiceType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PaymentAggregateTest {
    private static final Instant CREATED_AT = Instant.parse("2026-12-17T10:00:00Z");

    @Test
    void recordsEveryLegalTransitionInOrder() {
        final Payment payment = newPayment();
        payment.transition(PaymentStatus.FUNDS_HELD, "FUNDS_RESERVED", CREATED_AT.plusSeconds(1));
        payment.transition(PaymentStatus.SENT_TO_BILLER, "BILLER_REQUEST_SENT", CREATED_AT.plusSeconds(2));
        payment.transition(PaymentStatus.UNKNOWN, "BILLER_TIMEOUT", CREATED_AT.plusSeconds(3));

        assertThat(payment.status()).isEqualTo(PaymentStatus.UNKNOWN);
        assertThat(payment.unknownAt()).isEqualTo(CREATED_AT.plusSeconds(3));
        assertThat(payment.stateHistory()).hasSize(4);
        assertThat(payment.stateHistory().get(3).toStatus()).isEqualTo(PaymentStatus.UNKNOWN);
    }

    @Test
    void rejectsPaymentTotalsThatDoNotEqualBillPlusFee() {
        assertThatThrownBy(() -> new Payment(
                UUID.randomUUID(), "PL-1", UUID.randomUUID(), null, UUID.randomUUID(),
                "ELECTROCO", "ELECTRICITY", ServiceType.ELECTRICITY, "METER-1", "CUSTOMER-1",
                Map.of(), new BigDecimal("100.00"), new BigDecimal("2.50"), new BigDecimal("103.00"),
                "request-1", CREATED_AT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("billAmount + feeAmount");
    }

    @Test
    void stateHistoryCannotBeModifiedByCallers() {
        final Payment payment = newPayment();

        assertThatThrownBy(() -> payment.stateHistory().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }

    private static Payment newPayment() {
        return new Payment(UUID.randomUUID(), "PL-TEST-1", UUID.randomUUID(), null,
                UUID.randomUUID(), "ELECTROCO", "ELECTRICITY", ServiceType.ELECTRICITY,
                "METER-1", "CUSTOMER-1", Map.of(), new BigDecimal("100.00"),
                new BigDecimal("2.50"), new BigDecimal("102.50"), "request-1", CREATED_AT);
    }
}
