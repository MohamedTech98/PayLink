package com.paylink.pending;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.payment.BillInquiryCommand;
import com.paylink.payment.BillInquiryResult;
import com.paylink.payment.PayBillCommand;
import com.paylink.payment.PaymentResult;
import com.paylink.payment.PaymentStateHistoryEntry;
import com.paylink.payment.PaymentStatus;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Section 6 of docs/testing/PayLink_Test_Cases.md (Payment life cycle state history).
 */
class PaymentLifecyclePendingTest {

    @Test
    @DisplayName("TC-60 | FR-20, FR-25 | full lifecycle state transitions are recorded chronologically")
    void tc60_stateHistoryIsRecorded() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-60",
                    Map.of("meterNumber", "MTR-60"), null));

            final PaymentResult result = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc60-pay"));

            assertThat(result.status()).isEqualTo(PaymentStatus.COMPLETED);
            final var stored = h.paymentRepository.findById(result.paymentId()).orElseThrow();
            assertThat(stored.stateHistory())
                    .extracting(PaymentStateHistoryEntry::toStatus)
                    .containsExactly(
                            PaymentStatus.INITIATED,
                            PaymentStatus.FUNDS_HELD,
                            PaymentStatus.SENT_TO_BILLER,
                            PaymentStatus.COMPLETED);
            assertThat(stored.stateHistory()).allSatisfy(entry -> {
                assertThat(entry.reason()).isNotBlank();
                assertThat(entry.occurredAt()).isNotNull();
            });
        }
    }
}
