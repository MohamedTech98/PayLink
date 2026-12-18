package com.paylink.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.Supplier;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * ElectroCo v2 adapter. The v2 wire names used here are deliberately isolated in this class:
 * meter_id, invoice_ref, amount_piasters, payment_ref and status.
 */
public final class ElectroCoAdapter extends AbstractHttpBillerAdapter {
    private final String signingSecret;
    private final ObjectMapper mapper = new ObjectMapper();

    public ElectroCoAdapter(final URI baseUri, final Duration timeout, final String signingSecret) {
        this(baseUri, () -> timeout, signingSecret);
    }

    public ElectroCoAdapter(
            final URI baseUri, final Supplier<Duration> timeoutSupplier, final String signingSecret) {
        super(baseUri, timeoutSupplier);
        this.signingSecret = required(signingSecret, "signingSecret");
    }

    @Override
    public String billerCode() {
        return "ELECTROCO";
    }

    @Override
    public BillerInquiryResponse inquire(final BillerInquiryRequest request) {
        final String meter = required(request.inputs().get("meterNumber"), "meterNumber");
        final Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("meter_id", meter);
        final JsonNode response = sendSigned("/v2/inquiries", fields);
        return new BillerInquiryResponse(text(response, "invoice_ref"),
                new BigDecimal(text(response, "amount_pounds")), "EGP",
                response.path("description").asText(""));
    }

    @Override
    public BillerPaymentResponse pay(final BillerPaymentRequest request) {
        if (request.paymentAmount().signum() <= 0) {
            throw new IllegalArgumentException("billAmount must be positive");
        }
        final long piasters;
        try {
            piasters = request.paymentAmount().movePointRight(2).setScale(0, RoundingMode.UNNECESSARY).longValueExact();
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("billAmount must have at most 2 decimal places", exception);
        }
        final Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("payment_ref", request.paymentReference());
        fields.put("invoice_ref", request.customerReference());
        fields.put("amount_piasters", piasters);
        final JsonNode response = sendSigned("/v2/payments", fields);
        final String status = response.path("status").asText().toLowerCase(Locale.ROOT);
        final BillerPaymentResponse.Outcome outcome;
        if (status.equals("paid")) {
            outcome = BillerPaymentResponse.Outcome.SUCCESS;
        } else if (status.equals("rejected") || status.equals("failed")) {
            outcome = BillerPaymentResponse.Outcome.FAILED;
        } else {
            // Anything else is not a definite answer; never treat it as a failure (funds would be released).
            throw new BillerIntegrationException(BillerIntegrationException.FailureType.UNKNOWN_OUTCOME,
                    "ElectroCo returned an unrecognised status: " + status);
        }
        return new BillerPaymentResponse(request.paymentReference(), outcome,
                response.path("message").asText(""));
    }

    @Override
    public BillerStatusResponse queryStatus(final String paymentReference) {
        final Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("payment_ref", required(paymentReference, "paymentReference"));
        final JsonNode response = sendSigned("/v2/payment-status", fields);
        final String status = response.path("status").asText("unknown").toLowerCase(Locale.ROOT);
        final BillerStatusResponse.Status mapped = switch (status) {
            case "paid", "success" -> BillerStatusResponse.Status.SUCCESS;
            case "failed", "rejected" -> BillerStatusResponse.Status.FAILED;
            case "pending", "accepted" -> BillerStatusResponse.Status.PENDING;
            default -> BillerStatusResponse.Status.UNKNOWN;
        };
        return new BillerStatusResponse(paymentReference, mapped, response.path("message").asText(""));
    }

    private JsonNode sendSigned(final String path, final Map<String, Object> fields) {
        try {
            // The signature is computed over exactly the bytes that are sent.
            final String payload = mapper.writeValueAsString(fields);
            final String signature = hmacSha256(payload, signingSecret);
            return mapper.readTree(post(path, "application/json", payload,
                    Map.of("X-PayLink-Signature", signature, "X-API-Version", "2")));
        } catch (java.io.IOException exception) {
            throw new BillerIntegrationException("Invalid ElectroCo v2 JSON response", exception);
        }
    }

    private static String hmacSha256(final String payload, final String secret) {
        try {
            final Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException exception) {
            throw new IllegalStateException("HMAC-SHA256 is unavailable", exception);
        }
    }

    private static String text(final JsonNode node, final String field) {
        final JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            throw new BillerIntegrationException("ElectroCo response is missing " + field);
        }
        return value.asText();
    }

}
