package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.fees.ServiceType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PaymentRehydrationTest {

    private static final Instant CREATED = Instant.parse("2026-12-18T08:00:00Z");

    @Test
    void restoresStatusAndHistoryWithoutInventingNewTransitions() {
        final UUID paymentId = UUID.randomUUID();
        final Payment created = new Payment(paymentId, "PL-RESTORE", UUID.randomUUID(), null,
                UUID.randomUUID(), "TOPUPNET", "MOBILE", ServiceType.MOBILE,
                "BILL-1", "01000000000", Map.of("mobileNumber", "01000000000"),
                new BigDecimal("100.00"), new BigDecimal("1.50"), new BigDecimal("101.50"),
                "idempotency-1", CREATED);
        created.transition(PaymentStatus.FUNDS_HELD, "FUNDS_RESERVED", CREATED.plusSeconds(1));
        created.transition(PaymentStatus.SENT_TO_BILLER, "BILLER_REQUEST_SENT", CREATED.plusSeconds(2));
        created.setCallbackDeadline(CREATED.plusSeconds(1800), CREATED.plusSeconds(2));

        final Payment restored = Payment.restore(
                created.id(), created.paymentReference(), created.customerId(), created.agentId(),
                created.inquiryId(), created.billerCode(), created.serviceCode(), created.serviceType(),
                created.billerReference(), created.customerReference(), created.billerInputs(),
                created.billAmount(), created.feeAmount(), created.totalAmount(), created.idempotencyKey(),
                created.createdAt(), created.status(), created.failureReason(), created.billerErrorCode(),
                created.updatedAt(), created.callbackDeadline(), false, created.stateHistory());

        assertThat(restored.status()).isEqualTo(PaymentStatus.SENT_TO_BILLER);
        assertThat(restored.stateHistory()).containsExactlyElementsOf(created.stateHistory());
        assertThat(restored.callbackDeadline()).isEqualTo(created.callbackDeadline());
        assertThat(restored.unknownAt()).isNull();
    }

    @Test
    void rejectsPersistedStatusThatDoesNotMatchFinalHistoryEntry() {
        final Payment created = new Payment(UUID.randomUUID(), "PL-BAD-RESTORE", UUID.randomUUID(), null,
                UUID.randomUUID(), "ELECTROCO", "ELECTRICITY", ServiceType.ELECTRICITY,
                "BILL-1", "METER-1", Map.of("meterNumber", "METER-1"),
                new BigDecimal("100.00"), new BigDecimal("2.50"), new BigDecimal("102.50"),
                "idempotency-2", CREATED);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> Payment.restore(
                created.id(), created.paymentReference(), created.customerId(), null, created.inquiryId(),
                created.billerCode(), created.serviceCode(), created.serviceType(), created.billerReference(),
                created.customerReference(), created.billerInputs(), created.billAmount(), created.feeAmount(),
                created.totalAmount(), created.idempotencyKey(), created.createdAt(), PaymentStatus.COMPLETED,
                null, null, created.updatedAt(), null, false, List.of(
                        new PaymentStateHistoryEntry(null, PaymentStatus.INITIATED, "PAYMENT_CREATED", CREATED))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("does not match");
    }
}
