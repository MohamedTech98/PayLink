package com.paylink.pending;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.catalog.BillerDefinition;
import com.paylink.catalog.BillerServiceDefinition;
import com.paylink.integration.BillerInquiryRequest;
import com.paylink.integration.BillerInquiryResponse;
import com.paylink.integration.BillerPaymentRequest;
import com.paylink.integration.BillerPaymentResponse;
import com.paylink.integration.BillerPort;
import com.paylink.integration.BillerStatusResponse;
import com.paylink.payment.BillInquiryCommand;
import com.paylink.payment.BillInquiryResult;
import com.paylink.payment.PayBillCommand;
import com.paylink.payment.PaymentResult;
import com.paylink.payment.PaymentStatus;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Section 14 of docs/testing/PayLink_Test_Cases.md (Extensibility / Hard Case 8).
 */
class ExtensibilityPendingTest {

    @Test
    @DisplayName("TC-105 | HC-8, NFR Modifiability | add NewCo adapter and catalog config only; core modules remain decoupled")
    void tc105_addANewBillerWithoutChanging() throws IOException {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            // 1. Register NewCo integration adapter + catalog config only (zero edits to payment/wallet/fraud/fees)
            final BillerPort newCoAdapter = new BillerPort() {
                @Override
                public String billerCode() {
                    return "NEWCO";
                }

                @Override
                public BillerInquiryResponse inquire(final BillerInquiryRequest request) {
                    return new BillerInquiryResponse("NEW-INV-1", new BigDecimal("150.00"), "EGP", "Fiber bill");
                }

                @Override
                public BillerPaymentResponse pay(final BillerPaymentRequest request) {
                    return new BillerPaymentResponse(
                            request.paymentReference(), BillerPaymentResponse.Outcome.SUCCESS, "Paid at NewCo");
                }

                @Override
                public BillerStatusResponse queryStatus(final String paymentReference) {
                    return new BillerStatusResponse(paymentReference, BillerStatusResponse.Status.SUCCESS, "Paid");
                }
            };
            h.adaptersMap.put("NEWCO", newCoAdapter);
            h.catalogService.addOrReplace(new BillerDefinition("NEWCO", "NewCo Fiber", "REST/JSON", true,
                    List.of(new BillerServiceDefinition("INTERNET", "Fiber Internet", "INTERNET",
                            new BigDecimal("5.00"), new BigDecimal("10000.00"),
                            List.of("subscriberId"), true))));

            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "NEWCO", "INTERNET", "SUB-999",
                    Map.of("subscriberId", "SUB-999"), null));
            assertThat(quote.billAmount()).isEqualByComparingTo("150.00");
            assertThat(quote.feeAmount()).isEqualByComparingTo("2.00");

            final PaymentResult result = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc105-newco"));
            assertThat(result.status()).isEqualTo(PaymentStatus.COMPLETED);
            assertThat(h.walletService.getWalletBalance(customer.getUserId()).availableBalance())
                    .isEqualByComparingTo("848.00");

            // 2. Verify core business modules do not reference concrete biller adapter classes
            final List<String> corePackages = List.of("payment", "wallet", "fraud", "fees", "notifications", "reconciliation");
            for (final String pkg : corePackages) {
                final Path dir = Path.of("src/main/java/com/paylink", pkg);
                try (var stream = Files.walk(dir)) {
                    for (final Path file : stream.filter(p -> p.toString().endsWith(".java")).toList()) {
                        final String source = Files.readString(file);
                        assertThat(source)
                                .as("Core module %s (%s) must stay decoupled from concrete adapters", pkg, file.getFileName())
                                .doesNotContain("ElectroCoAdapter", "AquaCoAdapter", "TopUpNetAdapter");
                    }
                }
            }
        }
    }
}
