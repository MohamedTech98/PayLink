package com.paylink.payment;

import java.util.Optional;
import java.util.UUID;

/** Persistence port for the bill_inquiries table owned by the shared database schema. */
public interface PaymentInquiryRepository {
    PaymentInquiry save(PaymentInquiry inquiry);
    Optional<PaymentInquiry> findByIdAndCustomerId(UUID inquiryId, UUID customerId);
}
