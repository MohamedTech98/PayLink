package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paylink.catalog.BillerCatalogService;
import com.paylink.fees.FeeCalculator;
import com.paylink.fees.ServiceType;
import com.paylink.fraud.FraudCheckChain;
import com.paylink.integration.BillerAdapterFactory;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import org.junit.jupiter.api.Test;

class PaymentProcessingServiceTest {
    private static final UUID CUSTOMER_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID INQUIRY_ID = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private static final Instant NOW = Instant.parse("2026-12-17T10:00:00Z");

    @Test
    void idempotentReplayReturnsStoredResultWithoutRepeatingPaymentWork() {
        final Payment payment = payment();
        final PaymentResult stored = PaymentResult.from(payment, false);
        final PaymentRepository payments = mock(PaymentRepository.class);
        when(payments.findIdempotent(eq(CUSTOMER_ID), eq("idem-1"), anyString(), any(Instant.class)))
                .thenReturn(Optional.of(new PaymentRegistration(
                        PaymentRegistration.Outcome.REPLAY, payment, "request-hash", stored)));

        final PaymentInquiryRepository inquiries = mock(PaymentInquiryRepository.class);
        final BillerCatalogService catalog = mock(BillerCatalogService.class);
        final BillerAdapterFactory adapters = mock(BillerAdapterFactory.class);
        final FeeCalculator fees = mock(FeeCalculator.class);
        final PaymentExecutionContextProvider contexts = mock(PaymentExecutionContextProvider.class);
        final FraudCheckChain fraud = mock(FraudCheckChain.class);
        final PaymentTransactionService transactions = mock(PaymentTransactionService.class);
        final PaymentHistoryRepository history = mock(PaymentHistoryRepository.class);
        final PaymentResolutionService resolutions = mock(PaymentResolutionService.class);
        final ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
        final PaymentProcessingService service = new PaymentProcessingService(
                payments, inquiries, catalog, adapters, fees, contexts, fraud, transactions, history,
                resolutions, executor, Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofHours(24),
                Duration.ofMinutes(30), "http://localhost/callback");

        final PaymentResult result = service.pay(new PayBillCommand(
                CUSTOMER_ID, null, INQUIRY_ID, new BigDecimal("102.50"), "idem-1"));

        assertThat(result.idempotentReplay()).isTrue();
        assertThat(result.status()).isEqualTo(payment.status());
        assertThat(result.paymentReference()).isEqualTo(payment.paymentReference());
        verify(inquiries, never()).findByIdAndCustomerId(any(), any());
        verify(contexts, never()).loadForPayment(any());
        verify(fraud, never()).check(any());
        verify(transactions, never()).createIdempotently(any(), anyString(), any(Instant.class));
        verify(adapters, never()).getAdapter(anyString());
    }

    @Test
    void differentRequestWithTheSameKeyReturnsIdempotencyConflict() {
        final Payment payment = payment();
        final PaymentRepository payments = mock(PaymentRepository.class);
        when(payments.findIdempotent(eq(CUSTOMER_ID), eq("idem-1"), anyString(), any(Instant.class)))
                .thenReturn(Optional.of(new PaymentRegistration(
                        PaymentRegistration.Outcome.CONFLICT, payment, "original-hash")));
        final PaymentProcessingService service = service(payments);

        assertThatThrownBy(() -> service.pay(new PayBillCommand(
                CUSTOMER_ID, null, INQUIRY_ID, new BigDecimal("103.00"), "idem-1")))
                .isInstanceOfSatisfying(PaymentRequestException.class,
                        exception -> assertThat(exception.code()).isEqualTo("IDEMPOTENCY_CONFLICT"));
    }

    private static PaymentProcessingService service(final PaymentRepository payments) {
        return new PaymentProcessingService(
                payments,
                mock(PaymentInquiryRepository.class),
                mock(BillerCatalogService.class),
                mock(BillerAdapterFactory.class),
                mock(FeeCalculator.class),
                mock(PaymentExecutionContextProvider.class),
                mock(FraudCheckChain.class),
                mock(PaymentTransactionService.class),
                mock(PaymentHistoryRepository.class),
                mock(PaymentResolutionService.class),
                mock(ScheduledExecutorService.class),
                Clock.fixed(NOW, ZoneOffset.UTC),
                Duration.ofHours(24), Duration.ofMinutes(30), "http://localhost/callback");
    }

    private static Payment payment() {
        return new Payment(UUID.randomUUID(), "PL-IDEM-1", CUSTOMER_ID, null, INQUIRY_ID,
                "ELECTROCO", "ELECTRICITY", ServiceType.ELECTRICITY, "INV-1", "METER-1",
                Map.of("meterNumber", "METER-1"), new BigDecimal("100.00"),
                new BigDecimal("2.50"), new BigDecimal("102.50"), "idem-1", NOW);
    }
}
