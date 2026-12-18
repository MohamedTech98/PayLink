package com.paylink.pending;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.notifications.NotificationChannel;
import com.paylink.notifications.NotificationStatus;
import com.paylink.payment.BillInquiryCommand;
import com.paylink.payment.BillInquiryResult;
import com.paylink.payment.PayBillCommand;
import com.paylink.payment.PaymentResult;
import com.paylink.payment.PaymentStatus;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Section 10 of docs/testing/PayLink_Test_Cases.md (Notifications and retry DLQ behavior).
 */
class NotificationsPendingTest {

    @Test
    @DisplayName("TC-88 | FR-22 | SMS and push notifications are sent when payment completes")
    void tc88_notificationsOnCompletion() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-88",
                    Map.of("meterNumber", "MTR-88"), null));

            final PaymentResult result = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc88-pay"));

            assertThat(result.status()).isEqualTo(PaymentStatus.COMPLETED);
            final var list = h.notificationService.listForUser(customer.getUserId());
            assertThat(list).hasSize(2);
            assertThat(list).allSatisfy(n -> {
                assertThat(n.status()).isEqualTo(NotificationStatus.SENT.name());
                assertThat(n.message()).contains(result.paymentReference(), "ELECTROCO", "350.00");
            });
        }
    }

    @Test
    @DisplayName("TC-89 | FR-22, HC-3 | SMS and push notifications with failure reason are sent on failure")
    void tc89_notificationOnFailure() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            h.aquaMode.set("reject");
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "AQUACO", "WATER", "WTR-89",
                    Map.of("accountNumber", "WTR-89"), null));

            final PaymentResult result = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc89-pay"));

            assertThat(result.status()).isEqualTo(PaymentStatus.REFUNDED);
            final var list = h.notificationService.listForUser(customer.getUserId());
            assertThat(list).anySatisfy(n -> {
                assertThat(n.channel()).isEqualTo("SMS");
                assertThat(n.status()).isEqualTo("SENT");
                assertThat(n.message()).contains("AMOUNT_ABOVE_BILL");
            });
        }
    }

    @Test
    @DisplayName("TC-90 | HC-5, FR-23, BR-11 | SMS outage leaves payment Completed, retries 3 times, marks UNDELIVERED")
    void tc90_smsProviderDownAtCompletion() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            h.notificationProvider.setChannelDown(NotificationChannel.SMS, true);
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-90",
                    Map.of("meterNumber", "MTR-90"), null));

            final PaymentResult result = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc90-pay"));

            assertThat(result.status()).isEqualTo(PaymentStatus.COMPLETED);
            final var sms = h.notificationService.listForUser(customer.getUserId()).stream()
                    .filter(n -> "SMS".equals(n.channel())).findFirst().orElseThrow();
            assertThat(sms.status()).isEqualTo(NotificationStatus.UNDELIVERED.name());
            assertThat(sms.retryCount()).isEqualTo(3);
            assertThat(sms.attempts()).hasSize(4);

            final var push = h.notificationService.listForUser(customer.getUserId()).stream()
                    .filter(n -> "PUSH".equals(n.channel())).findFirst().orElseThrow();
            assertThat(push.status()).isEqualTo(NotificationStatus.SENT.name());
        }
    }

    @Test
    @DisplayName("TC-91 | FR-23, BR-11 | SMS failing twice and succeeding on 3rd attempt marks SENT with retryCount=2")
    void tc91_smsSucceedsOnTheThirdAttempt() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            h.notificationProvider.failNextAttempts(NotificationChannel.SMS, 2);
            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "ELECTROCO", "ELECTRICITY", "MTR-91",
                    Map.of("meterNumber", "MTR-91"), null));

            final PaymentResult result = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc91-pay"));

            assertThat(result.status()).isEqualTo(PaymentStatus.COMPLETED);
            final var sms = h.notificationService.listForUser(customer.getUserId()).stream()
                    .filter(n -> "SMS".equals(n.channel())).findFirst().orElseThrow();
            assertThat(sms.status()).isEqualTo(NotificationStatus.SENT.name());
            assertThat(sms.retryCount()).isEqualTo(2);
            assertThat(sms.attempts()).hasSize(3);
        }
    }

    @Test
    @DisplayName("TC-92 | C-3 | Rejected payment creates zero SMS/push notifications; reason is in immediate response")
    void tc92_noSmsForARejectedPayment() {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "1000.00");
            h.catalogService.addOrReplace(new com.paylink.catalog.BillerDefinition(
                    "TOPUPNET", "TopUpNet", "REST/JSON async", true,
                    java.util.List.of(new com.paylink.catalog.BillerServiceDefinition(
                            "MOBILE", "Mobile Top-up", "MOBILE",
                            new BigDecimal("1.00"), new BigDecimal("5000.00"),
                            java.util.List.of("mobileNumber"), true))));

            final BillInquiryResult quote = h.billInquiryService.inquire(new BillInquiryCommand(
                    customer.getUserId(), "TOPUPNET", "MOBILE", "01012345678",
                    Map.of("mobileNumber", "01012345678"), new BigDecimal("4.99")));
            final PaymentResult result = h.paymentProcessingService.pay(new PayBillCommand(
                    customer.getUserId(), null, quote.inquiryId(), quote.totalAmount(), "tc92-pay"));

            assertThat(result.status()).isEqualTo(PaymentStatus.REJECTED);
            assertThat(result.failureReason()).isEqualTo("AMOUNT_BELOW_MINIMUM");
            assertThat(h.notificationService.listForUser(customer.getUserId())).isEmpty();
        }
    }
}
