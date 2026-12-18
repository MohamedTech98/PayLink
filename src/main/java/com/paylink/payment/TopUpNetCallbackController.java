package com.paylink.payment;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Authenticates and accepts TopUpNet webhooks without depending on customer JWT authentication. */
@RestController
@RequestMapping("/api/payments/callbacks")
public class TopUpNetCallbackController {
    private final PaymentCallbackService callbacks;
    private final byte[] expectedToken;

    public TopUpNetCallbackController(
            final PaymentCallbackService callbacks,
            @Value("${TOPUPNET_CALLBACK_TOKEN:${paylink.payment.topupnet-callback-token:}}")
                    final String expectedToken) {
        this.callbacks = callbacks;
        if (expectedToken == null || expectedToken.isBlank()) {
            throw new IllegalStateException("TopUpNet callback token must be configured");
        }
        this.expectedToken = expectedToken.getBytes(StandardCharsets.UTF_8);
    }

    @PostMapping("/topupnet")
    public ResponseEntity<MapResponse> receive(
            @RequestHeader("X-PayLink-Callback-Token") final String token,
            @Valid @RequestBody final TopUpNetCallbackBody body) {
        if (!MessageDigest.isEqual(expectedToken, token.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new MapResponse("UNAUTHENTICATED", "Invalid biller callback token"));
        }
        final CallbackHandlingResult result = callbacks.handleTopUpNetCallback(
                new TopUpNetCallback(body.paymentReference(), body.status(), body.message()));
        return ResponseEntity.ok(new MapResponse(result.name(), result.name()));
    }

    public record MapResponse(String code, String message) {
    }
}
