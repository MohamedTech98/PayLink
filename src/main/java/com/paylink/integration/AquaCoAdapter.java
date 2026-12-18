package com.paylink.integration;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.util.function.Supplier;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** SOAP-style XML adapter. AquaCo's own XML tags and error codes stay inside this class. */
public final class AquaCoAdapter extends AbstractHttpBillerAdapter {
    private static final Pattern AMOUNT = Pattern.compile("<(?:billAmount|amount)>([^<]+)</");
    private static final Pattern REFERENCE = Pattern.compile("<(?:billReference|reference)>([^<]+)</");
    private static final Pattern CODE = Pattern.compile("<errorCode>([^<]+)</errorCode>");
    private static final Pattern STATUS = Pattern.compile("<status>([^<]+)</status>");

    public AquaCoAdapter(final URI baseUri, final Duration timeout) {
        this(baseUri, () -> timeout);
    }

    public AquaCoAdapter(final URI baseUri, final Supplier<Duration> timeoutSupplier) {
        super(baseUri, timeoutSupplier);
    }

    @Override
    public String billerCode() {
        return "AQUACO";
    }

    @Override
    public BillerInquiryResponse inquire(final BillerInquiryRequest request) {
        final String account = required(request.inputs().get("accountNumber"), "accountNumber");
        final String xml = "<InquiryRequest><accountNo>" + escapeXml(account) + "</accountNo></InquiryRequest>";
        final String response = post("/soap/inquiry", "text/xml; charset=utf-8", soap("Inquire", xml), Map.of());
        rejectError(response);
        final String reference = group(REFERENCE, response, "AquaCo bill reference missing");
        final BigDecimal amount;
        try {
            amount = new BigDecimal(group(AMOUNT, response, "AquaCo amount missing"));
        } catch (NumberFormatException exception) {
            throw new BillerIntegrationException(BillerIntegrationException.FailureType.UNKNOWN_OUTCOME,
                    null, "AquaCo returned an invalid amount", exception);
        }
        return new BillerInquiryResponse(reference, amount, "EGP", "Water bill");
    }

    @Override
    public BillerPaymentResponse pay(final BillerPaymentRequest request) {
        if (request.paymentAmount().compareTo(request.billAmount()) > 0) {
            throw new BillerIntegrationException(BillerIntegrationException.FailureType.CONFIRMED_REJECTION,
                    "202", "AquaCo rejected request: Payment exceeds the bill amount");
        }
        final String xml = "<PaymentRequest><reference>" + escapeXml(request.customerReference())
                + "</reference><paymentReference>" + escapeXml(request.paymentReference())
                + "</paymentReference><amount>" + request.paymentAmount().toPlainString() + "</amount></PaymentRequest>";
        final String response = post("/soap/payment", "text/xml; charset=utf-8", soap("Pay", xml), Map.of());
        rejectError(response);
        final String status = group(STATUS, response, "AquaCo status missing");
        final BillerPaymentResponse.Outcome outcome;
        if (status.equalsIgnoreCase("success")) {
            outcome = BillerPaymentResponse.Outcome.SUCCESS;
        } else if (status.equalsIgnoreCase("failed")) {
            outcome = BillerPaymentResponse.Outcome.FAILED;
        } else {
            throw new BillerIntegrationException(BillerIntegrationException.FailureType.UNKNOWN_OUTCOME,
                    "AquaCo returned an unrecognised status: " + status);
        }
        return new BillerPaymentResponse(request.paymentReference(), outcome, response);
    }

    @Override
    public BillerStatusResponse queryStatus(final String paymentReference) {
        final String xml = "<StatusRequest><paymentReference>" + escapeXml(required(paymentReference, "paymentReference"))
                + "</paymentReference></StatusRequest>";
        final String response = post("/soap/status", "text/xml; charset=utf-8", soap("QueryStatus", xml), Map.of());
        rejectError(response);
        final String status = group(STATUS, response, "AquaCo status missing");
        final BillerStatusResponse.Status mapped;
        if (status.equalsIgnoreCase("success")) {
            mapped = BillerStatusResponse.Status.SUCCESS;
        } else if (status.equalsIgnoreCase("failed")) {
            mapped = BillerStatusResponse.Status.FAILED;
        } else {
            mapped = BillerStatusResponse.Status.PENDING;
        }
        return new BillerStatusResponse(paymentReference, mapped, response);
    }

    private static void rejectError(final String response) {
        final Matcher matcher = CODE.matcher(response);
        if (matcher.find() && !matcher.group(1).equalsIgnoreCase("0")
                && !matcher.group(1).equalsIgnoreCase("NONE")) {
            throw new BillerIntegrationException(BillerIntegrationException.FailureType.CONFIRMED_REJECTION,
                    matcher.group(1), "AquaCo rejected request: " + mapError(matcher.group(1)));
        }
    }

    private static String mapError(final String code) {
        return switch (code) {
            case "101" -> "Invalid water account";
            case "202" -> "Payment exceeds the bill amount";
            case "303" -> "Bill is already paid";
            default -> "Biller error code " + code;
        };
    }

    private static String group(final Pattern pattern, final String value, final String error) {
        final Matcher matcher = pattern.matcher(value);
        if (!matcher.find()) {
            throw new BillerIntegrationException(error);
        }
        return matcher.group(1).trim();
    }

    private static String soap(final String operation, final String body) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\">"
                + "<soap:Body><" + operation + ">" + body + "</" + operation
                + "></soap:Body></soap:Envelope>";
    }

    private static String escapeXml(final String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }
}
