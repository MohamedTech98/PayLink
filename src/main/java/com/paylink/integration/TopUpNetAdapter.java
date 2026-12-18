package com.paylink.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.util.function.Supplier;
import java.util.Map;

/** TopUpNet returns ACCEPTED synchronously; the final outcome arrives through a callback. */
public final class TopUpNetAdapter extends AbstractHttpBillerAdapter {
    private final ObjectMapper mapper = new ObjectMapper();

    public TopUpNetAdapter(final URI baseUri, final Duration timeout) {
        this(baseUri, () -> timeout);
    }

    public TopUpNetAdapter(final URI baseUri, final Supplier<Duration> timeoutSupplier) {
        super(baseUri, timeoutSupplier);
    }

    @Override
    public String billerCode() {
        return "TOPUPNET";
    }

    @Override
    public BillerInquiryResponse inquire(final BillerInquiryRequest request) {
        final String mobile = required(request.inputs().get("mobileNumber"), "mobileNumber");
        final Map<String, Object> payload = new java.util.HashMap<>();
        payload.put("mobile_number", mobile);
        final String requestedAmount = request.inputs().get("amount");
        if (requestedAmount != null && !requestedAmount.isBlank()) {
            try {
                final BigDecimal amount = new BigDecimal(requestedAmount);
                if (amount.signum() <= 0 || amount.scale() > 2) {
                    throw new IllegalArgumentException("amount must be positive with at most two decimals");
                }
                payload.put("amount", amount);
            } catch (NumberFormatException exception) {
                throw new BillerIntegrationException(
                        BillerIntegrationException.FailureType.INVALID_REQUEST, null,
                        "TopUpNet inquiry amount is invalid", exception);
            }
        }
        final JsonNode response = postJson("/api/inquiries", payload);
        if (!response.hasNonNull("reference") || !response.hasNonNull("amount")) {
            throw new BillerIntegrationException("TopUpNet inquiry response is missing reference or amount");
        }
        final BigDecimal amount;
        try {
            // asText() is required: decimalValue() silently returns 0 for a JSON string such as "100.00".
            amount = new BigDecimal(response.get("amount").asText().trim());
        } catch (NumberFormatException exception) {
            throw new BillerIntegrationException("TopUpNet returned an invalid amount", exception);
        }
        return new BillerInquiryResponse(response.get("reference").asText(), amount, "EGP",
                response.path("description").asText("Mobile top-up"));
    }

    @Override
    public BillerPaymentResponse pay(final BillerPaymentRequest request) {
        final Map<String, Object> payload = new java.util.HashMap<>();
        payload.put("payment_reference", request.paymentReference());
        payload.put("mobile_number", request.customerReference());
        payload.put("amount", request.paymentAmount());
        if (request.callbackUrl() != null && !request.callbackUrl().isBlank()) {
            payload.put("callback_url", request.callbackUrl());
        }
        final JsonNode response = postJson("/api/payments", payload);
        final String status = response.path("status").asText("accepted");
        final BillerPaymentResponse.Outcome outcome;
        if (status.equalsIgnoreCase("accepted")) {
            outcome = BillerPaymentResponse.Outcome.ACCEPTED;
        } else if (status.equalsIgnoreCase("success")) {
            outcome = BillerPaymentResponse.Outcome.SUCCESS;
        } else if (status.equalsIgnoreCase("failed") || status.equalsIgnoreCase("rejected")) {
            outcome = BillerPaymentResponse.Outcome.FAILED;
        } else {
            throw new BillerIntegrationException(BillerIntegrationException.FailureType.UNKNOWN_OUTCOME,
                    "TopUpNet returned an unrecognised status: " + status);
        }
        return new BillerPaymentResponse(request.paymentReference(), outcome, response.path("message").asText(""));
    }

    @Override
    public BillerStatusResponse queryStatus(final String paymentReference) {
        final JsonNode response = postJson("/api/payment-status", Map.of("payment_reference", paymentReference));
        final String status = response.path("status").asText("pending").toLowerCase();
        final BillerStatusResponse.Status mapped = switch (status) {
            case "success" -> BillerStatusResponse.Status.SUCCESS;
            case "failed" -> BillerStatusResponse.Status.FAILED;
            case "pending", "accepted" -> BillerStatusResponse.Status.PENDING;
            default -> BillerStatusResponse.Status.UNKNOWN;
        };
        return new BillerStatusResponse(paymentReference, mapped, response.path("message").asText(""));
    }

    private JsonNode postJson(final String path, final Map<String, ?> body) {
        try {
            final String json = mapper.writeValueAsString(body);
            return mapper.readTree(post(path, "application/json", json, Map.of()));
        } catch (java.io.IOException exception) {
            throw new BillerIntegrationException("Invalid TopUpNet JSON response", exception);
        }
    }
}
