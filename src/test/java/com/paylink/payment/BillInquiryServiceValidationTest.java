package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paylink.catalog.BillerCatalogService;
import com.paylink.fees.FeeCalculator;
import com.paylink.fees.FeeConfig;
import com.paylink.integration.BillerAdapterFactory;
import com.paylink.integration.BillerInquiryResponse;
import com.paylink.integration.BillerPort;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BillInquiryServiceValidationTest {
    private static FeeCalculator feeCalculator() {
        return new FeeCalculator(new FeeConfig(new BigDecimal("2.50"), new BigDecimal("0.015"),
                new BigDecimal("1.00"), new BigDecimal("200.00"), new BigDecimal("2.00"),
                new BigDecimal("4.00"), null));
    }

    @Test
    void rejectsProviderQuoteAboveConfiguredServiceMaximum() {
        final BillerPort biller = mock(BillerPort.class);
        when(biller.inquire(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new BillerInquiryResponse("INV-1", new BigDecimal("10000.01"), "EGP", "Bill"));
        final BillInquiryService service = new BillInquiryService(new BillerCatalogService(),
                new BillerAdapterFactory(Map.of("ELECTROCO", biller)), feeCalculator(),
                mock(PaymentInquiryRepository.class), mock(com.paylink.payment.PaymentHistoryRepository.class),
                Clock.fixed(Instant.parse("2026-12-17T10:00:00Z"), ZoneOffset.UTC));

        assertThatThrownBy(() -> service.inquire(new BillInquiryCommand(UUID.randomUUID(),
                "ELECTROCO", "ELECTRICITY", "METER-1", Map.of("meterNumber", "METER-1"), null)))
                .isInstanceOf(PaymentRequestException.class)
                .hasMessageContaining("outside the configured service limits");
    }

    @Test
    void rejectsOutOfRangeMobileTopUpBeforeCallingProvider() {
        final BillerPort biller = mock(BillerPort.class);
        final BillInquiryService service = new BillInquiryService(new BillerCatalogService(),
                new BillerAdapterFactory(Map.of("TOPUPNET", biller)), feeCalculator(),
                mock(PaymentInquiryRepository.class), mock(com.paylink.payment.PaymentHistoryRepository.class),
                Clock.systemUTC());

        assertThatThrownBy(() -> service.inquire(new BillInquiryCommand(UUID.randomUUID(),
                "TOPUPNET", "MOBILE", "01000000000", Map.of("mobileNumber", "01000000000"),
                new BigDecimal("5000.01"))))
                .isInstanceOf(PaymentRequestException.class)
                .hasMessageContaining("outside the configured service limits");
        verify(biller, never()).inquire(org.mockito.ArgumentMatchers.any());
    }
}
