package com.paylink.pending;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paylink.catalog.BillerCatalogService;
import com.paylink.catalog.BillerDefinition;
import com.paylink.catalog.BillerServiceDefinition;
import com.paylink.fees.FeeCalculator;
import com.paylink.fees.FeeConfig;
import com.paylink.integration.BillerAdapterFactory;
import com.paylink.integration.BillerInquiryRequest;
import com.paylink.integration.BillerInquiryResponse;
import com.paylink.integration.BillerIntegrationException;
import com.paylink.integration.BillerPort;
import com.paylink.payment.BillInquiryCommand;
import com.paylink.payment.BillInquiryResult;
import com.paylink.payment.BillInquiryService;
import com.paylink.payment.BillerExchangeRecord;
import com.paylink.payment.PaymentHistoryRepository;
import com.paylink.payment.PaymentInquiry;
import com.paylink.payment.PaymentInquiryRepository;
import com.paylink.payment.PaymentRequestException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
/**
 * Section 3 of docs/testing/PayLink_Test_Cases.md (Catalog and bill inquiry).
 * Remaining end-to-end scenarios stay disabled until their full workflows can be tested. Selected
 * service-level cases are implemented here with real assertions against existing production components.
 * Credits: templates from Lab 6 (Software Testing, Advanced Software Engineering); oracle: the PayLink brief.
 */
class CatalogInquiryPendingTest {
    @Test
    @Disabled("TC-21: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-21 | FR-7 | boundary: none (normal valid input, no edge)")
    void tc21_listBillersWithTheirInputFields() {
        // Given Customer is Verified and logged in (valid token)
        //   And ElectroCo, AquaCo and TopUpNet are active
        // When the customer lists the billers
        // Then Each biller shows its services and required input fields (ElectroCo: meter number)
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-22: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-22 | FR-6 | boundary: state change active -> disabled")
    void tc22_aDisabledBillerCannotBePaid() {
        // Given Customer is Verified and logged in (valid token)
        //   And Wallet: available 1,000.00 EGP, held 0.00 EGP
        //   And An admin is logged in
        //   And ElectroCo is active
        // When the admin disables ElectroCo, then the customer lists the billers and tries to pay ElectroCo
        // Then Biller not listed
        //   And payment rejected
        //   And no hold
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @DisplayName("TC-23 (catalog unit scope) | a service is stored with its configured amount bounds")
    void tc23_adminAddsAServiceWithBounds() {
        final BillerCatalogService catalog = new BillerCatalogService();
        final BillerDefinition updated = new BillerDefinition("ELECTROCO", "ElectroCo", "REST/JSON", true,
                List.of(
                        new BillerServiceDefinition("ELECTRICITY", "Electricity", "ELECTRICITY",
                                new BigDecimal("5.00"), new BigDecimal("10000.00"), List.of("meterNumber"), true),
                        new BillerServiceDefinition("GAS", "Gas", "GAS",
                                new BigDecimal("5.00"), new BigDecimal("10000.00"), List.of("accountNumber"), true)));

        catalog.addOrReplace(updated);

        final BillerServiceDefinition gas = catalog.requireActiveService("ELECTROCO", "GAS");
        assertThat(gas.minimumAmount()).isEqualByComparingTo("5.00");
        assertThat(gas.maximumAmount()).isEqualByComparingTo("10000.00");
    }

    @Test
    @DisplayName("TC-24 (inquiry unit scope) | bill amount, fee and total are returned")
    void tc24_billInquiryShowsAmountFeeAnd() {
        final BillerPort biller = mock(BillerPort.class);
        when(biller.inquire(any(BillerInquiryRequest.class))).thenReturn(
                new BillerInquiryResponse("INV-1", new BigDecimal("350.00"), "EGP", "Electricity bill"));
        final PaymentInquiryRepository inquiries = mock(PaymentInquiryRepository.class);
        when(inquiries.save(any(PaymentInquiry.class))).thenAnswer(invocation -> invocation.getArgument(0));
        final BillInquiryService service = new BillInquiryService(new BillerCatalogService(),
                new BillerAdapterFactory(Map.of("ELECTROCO", biller)), feeCalculator(), inquiries,
                mock(PaymentHistoryRepository.class),
                Clock.fixed(Instant.parse("2026-12-18T08:00:00Z"), ZoneOffset.UTC));

        final BillInquiryResult result = service.inquire(new BillInquiryCommand(
                UUID.randomUUID(), "ELECTROCO", "ELECTRICITY", "METER-1",
                Map.of("meterNumber", "METER-1"), null));

        assertThat(result.billAmount()).isEqualByComparingTo("350.00");
        assertThat(result.feeAmount()).isEqualByComparingTo("2.50");
        assertThat(result.totalAmount()).isEqualByComparingTo("352.50");
    }

    @Test
    @DisplayName("TC-25 (inquiry unit scope) | an unknown service is rejected before contacting a biller")
    void tc25_inquiryForAServiceThatDoes() {
        final BillerAdapterFactory adapters = mock(BillerAdapterFactory.class);
        final FeeCalculator fees = new FeeCalculator(new FeeConfig(
                new BigDecimal("2.50"), new BigDecimal("0.015"), new BigDecimal("1.00"),
                new BigDecimal("200.00"), new BigDecimal("2.00"), new BigDecimal("4.00"), null));
        final BillInquiryService service = new BillInquiryService(
                new BillerCatalogService(), adapters, fees, mock(PaymentInquiryRepository.class),
                mock(PaymentHistoryRepository.class),
                Clock.fixed(Instant.parse("2026-12-18T08:00:00Z"), ZoneOffset.UTC));

        assertThatThrownBy(() -> service.inquire(new BillInquiryCommand(
                UUID.randomUUID(), "ELECTROCO", "UNKNOWN_SERVICE", "METER-1",
                Map.of("meterNumber", "METER-1"), null)))
                .isInstanceOfSatisfying(PaymentRequestException.class,
                        exception -> assertThat(exception.code()).isEqualTo("BILLER_DISABLED"));
        verify(adapters, never()).getAdapter(anyString());
    }

    @Test
    @DisplayName("TC-26 (inquiry unit scope) | a confirmed biller refusal is mapped and not persisted")
    void tc26_billerErrorOnInquiry() {
        final BillerPort biller = mock(BillerPort.class);
        when(biller.inquire(any(BillerInquiryRequest.class))).thenThrow(
                new BillerIntegrationException(BillerIntegrationException.FailureType.CONFIRMED_REJECTION,
                        "404", "Bill not found"));
        final PaymentInquiryRepository inquiries = mock(PaymentInquiryRepository.class);
        final PaymentHistoryRepository history = mock(PaymentHistoryRepository.class);
        final BillInquiryService service = new BillInquiryService(new BillerCatalogService(),
                new BillerAdapterFactory(Map.of("ELECTROCO", biller)), feeCalculator(), inquiries, history,
                Clock.fixed(Instant.parse("2026-12-18T08:00:00Z"), ZoneOffset.UTC));

        assertThatThrownBy(() -> service.inquire(new BillInquiryCommand(
                UUID.randomUUID(), "ELECTROCO", "ELECTRICITY", "METER-1",
                Map.of("meterNumber", "METER-1"), null)))
                .isInstanceOfSatisfying(PaymentRequestException.class,
                        exception -> assertThat(exception.code()).isEqualTo("BILL_NOT_FOUND"));
        verify(inquiries, never()).save(any(PaymentInquiry.class));
        verify(history, never()).recordBillerExchange(any(BillerExchangeRecord.class));
    }

    private static FeeCalculator feeCalculator() {
        return new FeeCalculator(new FeeConfig(
                new BigDecimal("2.50"), new BigDecimal("0.015"), new BigDecimal("1.00"),
                new BigDecimal("200.00"), new BigDecimal("2.00"), new BigDecimal("4.00"), null));
    }

}
