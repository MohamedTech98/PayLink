package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paylink.fees.ServiceType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

class PaymentLateCallbackTest {
    @Test
    void lateCallbackAfterUnknownIsLoggedButDoesNotCaptureTheHold() {
        final Instant now = Instant.parse("2026-12-17T10:00:00Z");
        final Payment payment = new Payment(UUID.randomUUID(), "PL-LATE-1", UUID.randomUUID(), null,
                UUID.randomUUID(), "TOPUPNET", "MOBILE", ServiceType.MOBILE,
                "TOPUPNET-REF", "01000000000", Map.of("mobileNumber", "01000000000"),
                new BigDecimal("100.00"), new BigDecimal("1.50"), new BigDecimal("101.50"),
                "idempotency-1", now);
        payment.transition(PaymentStatus.FUNDS_HELD, "FUNDS_RESERVED", now.plusSeconds(1));
        payment.transition(PaymentStatus.SENT_TO_BILLER, "BILLER_REQUEST_SENT", now.plusSeconds(2));
        payment.transition(PaymentStatus.UNKNOWN, "TOPUPNET_CALLBACK_TIMEOUT", now.plusSeconds(3));

        final PaymentRepository payments = mock(PaymentRepository.class);
        final WalletHoldPort wallet = mock(WalletHoldPort.class);
        final PaymentHistoryRepository history = mock(PaymentHistoryRepository.class);
        when(payments.findByReferenceForUpdate("PL-LATE-1")).thenReturn(Optional.of(payment));
        final PaymentTransactionService service = new PaymentTransactionService(
                payments, wallet, history, null, mock(ApplicationEventPublisher.class));

        final CallbackHandlingResult result = service.applyCallback(
                new TopUpNetCallback("PL-LATE-1", "success", "paid"), now.plusSeconds(4));

        assertThat(result).isEqualTo(CallbackHandlingResult.CONFLICT_IGNORED);
        assertThat(payment.status()).isEqualTo(PaymentStatus.UNKNOWN);
        verify(wallet, never()).captureHold(any(), any());
        verify(payments, never()).save(any());
        verify(history).recordCallback(any(CallbackLogRecord.class));
    }
    @Test
    void callbackAfterDeadlineMovesSentPaymentToUnknownAndSchedulesRequery() {
        final Instant acceptedAt = Instant.parse("2026-12-17T10:00:00Z");
        final Payment payment = new Payment(UUID.randomUUID(), "PL-LATE-DEADLINE", UUID.randomUUID(), null,
                UUID.randomUUID(), "TOPUPNET", "MOBILE", ServiceType.MOBILE,
                "TOPUPNET-REF", "01000000000", Map.of("mobileNumber", "01000000000"),
                new BigDecimal("100.00"), new BigDecimal("1.50"), new BigDecimal("101.50"),
                "idempotency-2", acceptedAt);
        payment.transition(PaymentStatus.FUNDS_HELD, "FUNDS_RESERVED", acceptedAt.plusSeconds(1));
        payment.transition(PaymentStatus.SENT_TO_BILLER, "BILLER_REQUEST_SENT", acceptedAt.plusSeconds(2));
        payment.setCallbackDeadline(acceptedAt.plusSeconds(60), acceptedAt.plusSeconds(3));

        final PaymentRepository payments = mock(PaymentRepository.class);
        final WalletHoldPort wallet = mock(WalletHoldPort.class);
        final PaymentHistoryRepository history = mock(PaymentHistoryRepository.class);
        final PaymentTransactionService transactions = new PaymentTransactionService(
                payments, wallet, history, null, mock(ApplicationEventPublisher.class));
        when(payments.findByReferenceForUpdate("PL-LATE-DEADLINE")).thenReturn(Optional.of(payment));
        final PaymentResolutionService resolutions = mock(PaymentResolutionService.class);
        final PaymentCallbackService callbacks = new PaymentCallbackService(
                transactions, resolutions, java.time.Clock.fixed(
                        acceptedAt.plusSeconds(61), java.time.ZoneOffset.UTC));

        final CallbackHandlingResult result = callbacks.handleTopUpNetCallback(
                new TopUpNetCallback("PL-LATE-DEADLINE", "success", "too late"));

        assertThat(result).isEqualTo(CallbackHandlingResult.LATE_CALLBACK_IGNORED);
        assertThat(payment.status()).isEqualTo(PaymentStatus.UNKNOWN);
        verify(wallet, never()).captureHold(any(), any());
        verify(history).recordCallback(any(CallbackLogRecord.class));
        verify(resolutions).scheduleIfUnknown("PL-LATE-DEADLINE");
    }

    @Test
    void duplicateSuccessCallbackDoesNotCaptureTwice() {
        final Instant now = Instant.parse("2026-12-17T10:00:00Z");
        final Payment payment = new Payment(UUID.randomUUID(), "PL-DUPLICATE", UUID.randomUUID(), null,
                UUID.randomUUID(), "TOPUPNET", "MOBILE", ServiceType.MOBILE,
                "TOPUPNET-REF", "01000000000", Map.of("mobileNumber", "01000000000"),
                new BigDecimal("100.00"), new BigDecimal("1.50"), new BigDecimal("101.50"),
                "idempotency-3", now);
        payment.transition(PaymentStatus.FUNDS_HELD, "FUNDS_RESERVED", now.plusSeconds(1));
        payment.transition(PaymentStatus.SENT_TO_BILLER, "BILLER_REQUEST_SENT", now.plusSeconds(2));
        payment.transition(PaymentStatus.COMPLETED, "TOPUPNET_CALLBACK_SUCCESS", now.plusSeconds(3));

        final PaymentRepository payments = mock(PaymentRepository.class);
        final WalletHoldPort wallet = mock(WalletHoldPort.class);
        final PaymentHistoryRepository history = mock(PaymentHistoryRepository.class);
        when(payments.findByReferenceForUpdate("PL-DUPLICATE")).thenReturn(Optional.of(payment));
        final PaymentTransactionService service = new PaymentTransactionService(
                payments, wallet, history, null, mock(ApplicationEventPublisher.class));

        final CallbackHandlingResult result = service.applyCallback(
                new TopUpNetCallback("PL-DUPLICATE", "success", "duplicate"), now.plusSeconds(4));

        assertThat(result).isEqualTo(CallbackHandlingResult.DUPLICATE_IGNORED);
        assertThat(payment.status()).isEqualTo(PaymentStatus.COMPLETED);
        verify(wallet, never()).captureHold(any(), any());
        verify(payments, never()).save(any());
        verify(history).recordCallback(any(CallbackLogRecord.class));
    }

    @Test
    void successfulCallbackRefreshesTheStoredIdempotentResponse() {
        final Instant now = Instant.parse("2026-12-17T10:00:00Z");
        final UUID customerId = UUID.randomUUID();
        final Payment payment = new Payment(UUID.randomUUID(), "PL-CALLBACK-REPLAY", customerId, null,
                UUID.randomUUID(), "TOPUPNET", "MOBILE", ServiceType.MOBILE,
                "TOPUPNET-REF", "01000000000", Map.of("mobileNumber", "01000000000"),
                new BigDecimal("100.00"), new BigDecimal("1.50"), new BigDecimal("101.50"),
                "idempotency-callback", now);
        payment.transition(PaymentStatus.FUNDS_HELD, "FUNDS_RESERVED", now.plusSeconds(1));
        payment.transition(PaymentStatus.SENT_TO_BILLER, "BILLER_REQUEST_SENT", now.plusSeconds(2));

        final PaymentRepository payments = mock(PaymentRepository.class);
        final WalletHoldPort wallet = mock(WalletHoldPort.class);
        final PaymentHistoryRepository history = mock(PaymentHistoryRepository.class);
        when(payments.findByReferenceForUpdate("PL-CALLBACK-REPLAY")).thenReturn(Optional.of(payment));
        final PaymentTransactionService service = new PaymentTransactionService(
                payments, wallet, history, null, mock(ApplicationEventPublisher.class));

        final CallbackHandlingResult result = service.applyCallback(
                new TopUpNetCallback("PL-CALLBACK-REPLAY", "success", "confirmed"), now.plusSeconds(3));

        assertThat(result).isEqualTo(CallbackHandlingResult.PROCESSED);
        assertThat(payment.status()).isEqualTo(PaymentStatus.COMPLETED);
        verify(payments).storeIdempotentResponse(eq(payment.id()), argThat(response ->
                response.status() == PaymentStatus.COMPLETED
                        && !response.idempotentReplay()));
    }

}
