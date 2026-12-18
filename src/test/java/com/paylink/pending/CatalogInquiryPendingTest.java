package com.paylink.pending;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Section 3 of docs/testing/PayLink_Test_Cases.md (Catalog and bill inquiry).
 */
class CatalogInquiryPendingTest {

    @Test
    @DisplayName("TC-21 | FR-7 | list active billers with their services and required input fields")
    void tc21_listBillersWithTheirInputFields() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final MockMvc mvc = h.mockMvc();

            mvc.perform(get("/api/catalog/billers"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.code=='ELECTROCO')].services[0].requiredInputFields[0]")
                            .value("meterNumber"))
                    .andExpect(jsonPath("$[?(@.code=='AQUACO')].services[0].requiredInputFields[0]")
                            .value("accountNumber"))
                    .andExpect(jsonPath("$[?(@.code=='TOPUPNET')].services[0].requiredInputFields[0]")
                            .value("mobileNumber"));
        }
    }

    @Test
    @DisplayName("TC-22 | FR-6 | disabled biller is hidden from active listing and payments to it are rejected")
    void tc22_aDisabledBillerCannotBePaid() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final String token = h.tokenFor(customer);
            final MockMvc mvc = h.mockMvc();

            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-1",
                    Map.of("meterNumber", "MTR-1"), null));

            h.catalogService.setBillerActive("ELECTROCO", false);

            mvc.perform(get("/api/catalog/billers"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.code=='ELECTROCO')]").isEmpty());

            mvc.perform(post("/api/payments")
                            .header("Authorization", "Bearer " + token)
                            .header("Idempotency-Key", "idem-disabled-1")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"inquiry_id\":\"" + quote.inquiryId()
                                    + "\",\"expected_total\":" + quote.totalAmount() + "}"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("BILLER_DISABLED"));

            assertThat(h.walletService.getWalletBalance(customer.getUserId()).heldBalance())
                    .isEqualByComparingTo("0.00");
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).availableBalance())
                    .isEqualByComparingTo("1000.00");
        }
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
