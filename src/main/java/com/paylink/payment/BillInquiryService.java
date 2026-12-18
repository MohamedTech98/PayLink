package com.paylink.payment;

import com.paylink.catalog.BillerCatalogService;
import com.paylink.catalog.BillerServiceDefinition;
import com.paylink.fees.FeeCalculator;
import com.paylink.fees.ServiceType;
import com.paylink.integration.BillerAdapterFactory;
import com.paylink.integration.BillerInquiryRequest;
import com.paylink.integration.BillerInquiryResponse;
import com.paylink.integration.BillerIntegrationException;
import com.paylink.integration.BillerPort;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Executes bill inquiries, applies the fee strategy and persists the quote for later payment. */
public class BillInquiryService {
    private static final ZoneId CAIRO = ZoneId.of("Africa/Cairo");
    private final BillerCatalogService catalog;
    private final BillerAdapterFactory adapters;
    private final FeeCalculator feeCalculator;
    private final PaymentInquiryRepository inquiries;
    private final PaymentHistoryRepository history;
    private final Clock clock;

    public BillInquiryService(
            final BillerCatalogService catalog,
            final BillerAdapterFactory adapters,
            final FeeCalculator feeCalculator,
            final PaymentInquiryRepository inquiries,
            final PaymentHistoryRepository history,
            final Clock clock) {
        this.catalog = catalog;
        this.adapters = adapters;
        this.feeCalculator = feeCalculator;
        this.inquiries = inquiries;
        this.history = history;
        this.clock = clock;
    }

    public BillInquiryResult inquire(final BillInquiryCommand command) {
        final BillerServiceDefinition service;
        try {
            service = catalog.requireActiveService(command.billerCode(), command.serviceCode());
        } catch (IllegalArgumentException exception) {
            throw new PaymentRequestException("BILLER_DISABLED", 422,
                    "The biller or service is unknown or disabled", exception);
        }

        final ServiceType serviceType = parseServiceType(service.serviceType());
        validateInputs(service, command.inputs());
        final Map<String, String> billerInputs = new HashMap<>(command.inputs());
        if (serviceType == ServiceType.MOBILE) {
            validateRequestedTopUp(command, service);
            billerInputs.put("amount", command.requestedAmount().toPlainString());
        }

        final BillerPort biller;
        try {
            biller = adapters.getAdapter(command.billerCode());
        } catch (IllegalArgumentException exception) {
            throw new PaymentRequestException("BILLER_DISABLED", 422,
                    "No active integration is configured for this biller", exception);
        }
        final BillerInquiryResponse response;
        try {
            response = biller.inquire(new BillerInquiryRequest(command.customerReference(), billerInputs));
        } catch (BillerIntegrationException exception) {
            throw mapInquiryFailure(exception);
        } catch (RuntimeException exception) {
            throw new PaymentRequestException("BILLER_UNAVAILABLE", 503,
                    "The biller is temporarily unavailable", exception);
        }

        if (response == null || response.billAmount() == null
                || response.billerReference() == null || response.billerReference().isBlank()) {
            throw new PaymentRequestException("BILLER_ERROR", 502,
                    "The biller returned an incomplete inquiry response");
        }
        validateProviderAmount(response.billAmount(), service);
        if (!"EGP".equalsIgnoreCase(response.currency())) {
            throw new PaymentRequestException("BILLER_ERROR", 502,
                    "The biller returned an unsupported currency");
        }
        if (serviceType == ServiceType.MOBILE
                && response.billAmount().compareTo(command.requestedAmount()) != 0) {
            throw new PaymentRequestException("AMOUNT_MISMATCH", 422,
                    "The biller quote differs from the requested top-up amount");
        }

        final Instant now = clock.instant();
        final LocalDate cairoDate = LocalDate.ofInstant(now, CAIRO);
        final BigDecimal fee = feeCalculator.feeFor(
                serviceType, command.billerCode(), response.billAmount(), cairoDate);
        final PaymentInquiry inquiry = new PaymentInquiry(
                UUID.randomUUID(), command.customerId(), command.billerCode(), command.serviceCode(),
                serviceType, response.billerReference(), command.customerReference(), billerInputs,
                response.billAmount(), fee, response.billAmount().add(fee), "EGP",
                response.description(), now);
        final PaymentInquiry saved = inquiries.save(inquiry);
        history.recordBillerExchange(new BillerExchangeRecord(null, saved.id(), "INQUIRE",
                inquiryRequestSummary(command), inquiryResponseSummary(response), "SUCCESS", null, now));
        return BillInquiryResult.from(saved);
    }

    private static void validateRequestedTopUp(
            final BillInquiryCommand command, final BillerServiceDefinition service) {
        if (command.requestedAmount() == null) {
            throw new PaymentRequestException("VALIDATION_ERROR", 422,
                    "Mobile top-up requires a customer-chosen amount");
        }
        if (command.requestedAmount().scale() > 2
                || command.requestedAmount().compareTo(service.minimumAmount()) < 0
                || command.requestedAmount().compareTo(service.maximumAmount()) > 0) {
            throw new PaymentRequestException("AMOUNT_OUT_OF_RANGE", 422,
                    "The requested top-up amount is outside the configured service limits");
        }
    }

    private static void validateProviderAmount(
            final BigDecimal amount, final BillerServiceDefinition service) {
        if (amount.signum() <= 0 || amount.scale() > 2) {
            throw new PaymentRequestException("BILLER_ERROR", 502,
                    "The biller returned an invalid EGP amount");
        }
        if (amount.compareTo(service.minimumAmount()) < 0
                || amount.compareTo(service.maximumAmount()) > 0) {
            throw new PaymentRequestException("AMOUNT_OUT_OF_RANGE", 422,
                    "The biller amount is outside the configured service limits");
        }
    }

    private static void validateInputs(
            final BillerServiceDefinition service, final Map<String, String> suppliedInputs) {
        for (String required : service.requiredInputFields()) {
            final String value = suppliedInputs.get(required);
            if (value == null || value.isBlank()) {
                throw new PaymentRequestException("VALIDATION_ERROR", 422,
                        "Missing required biller input: " + required);
            }
        }
    }

    private static ServiceType parseServiceType(final String value) {
        try {
            return ServiceType.valueOf(value.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new PaymentRequestException("VALIDATION_ERROR", 422,
                    "The biller service has an unsupported service type", exception);
        }
    }

    private static String inquiryRequestSummary(final BillInquiryCommand command) {
        return "biller=" + command.billerCode() + ", service=" + command.serviceCode()
                + ", customerReference=" + maskReference(command.customerReference());
    }

    private static String inquiryResponseSummary(final BillerInquiryResponse response) {
        return "billerReference=" + maskReference(response.billerReference())
                + ", amount=" + response.billAmount().toPlainString()
                + ", currency=" + response.currency();
    }

    private static String maskReference(final String reference) {
        if (reference == null || reference.length() <= 4) {
            return "****";
        }
        return "*".repeat(reference.length() - 4) + reference.substring(reference.length() - 4);
    }

    private static PaymentRequestException mapInquiryFailure(final BillerIntegrationException exception) {
        return switch (exception.failureType()) {
            case CONFIRMED_REJECTION -> new PaymentRequestException(
                    "BILL_NOT_FOUND", 404, "No payable bill was found for the supplied reference", exception);
            case INVALID_REQUEST -> new PaymentRequestException(
                    "VALIDATION_ERROR", 422, "The biller rejected the inquiry input", exception);
            case TIMEOUT, TRANSPORT_ERROR, UNKNOWN_OUTCOME -> new PaymentRequestException(
                    "BILLER_UNAVAILABLE", 503, "The biller is temporarily unavailable", exception);
        };
    }
}
