package com.paylink.payment;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Creates a stable SHA-256 fingerprint for the semantic body of a pay request. */
public final class PaymentRequestFingerprint {
    private PaymentRequestFingerprint() {
    }

    public static String forCommand(final PayBillCommand command) {
        final String agentId = agentIdText(command.agentId());
        final String canonical = String.join("\n",
                command.customerId().toString(), agentId, command.inquiryId().toString(),
                command.expectedTotal().stripTrailingZeros().toPlainString());
        try {
            final byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required by the Java platform", exception);
        }
    }

    private static String agentIdText(final java.util.UUID agentId) {
        if (agentId == null) {
            return "";
        }
        return agentId.toString();
    }
}
