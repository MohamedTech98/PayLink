package com.paylink.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class BillerAdapterContractTest {
    @Test
    void electroCoV2ConvertsPoundsToPiastersAndSignsTheRequest() throws Exception {
        AtomicReference<String> body = new AtomicReference<>();
        AtomicReference<String> signature = new AtomicReference<>();
        final HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/v2/payments", exchange -> {
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            signature.set(exchange.getRequestHeaders().getFirst("X-PayLink-Signature"));
            final byte[] response = "{\"status\":\"paid\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        try {
            ElectroCoAdapter adapter = new ElectroCoAdapter(
                    URI.create("http://localhost:" + server.getAddress().getPort()),
                    Duration.ofSeconds(2), "test-secret");
            final BillerPaymentResponse response = adapter.pay(new BillerPaymentRequest(
                    "PAY-1", "INV-1", new BigDecimal("350.00"), "EGP"));

            assertThat(response.outcome()).isEqualTo(BillerPaymentResponse.Outcome.SUCCESS);
            assertThat(body.get()).contains("\"amount_piasters\":35000", "\"invoice_ref\":\"INV-1\"");
            assertThat(signature.get()).isNotBlank();
        } finally {
            server.stop(0);
        }
    }

    @Test
    void aquaCoMapsItsOverpaymentErrorCode() throws Exception {
        final HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/soap/payment", exchange -> {
            exchange.getRequestBody().readAllBytes();
            final byte[] response = "<Envelope><Body><errorCode>202</errorCode></Body></Envelope>"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/xml");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        try {
            AquaCoAdapter adapter = new AquaCoAdapter(
                    URI.create("http://localhost:" + server.getAddress().getPort()), Duration.ofSeconds(2));
            assertThatThrownBy(() -> adapter.pay(new BillerPaymentRequest(
                    "PAY-2", "BILL-2", new BigDecimal("150.00"), "EGP")))
                    .isInstanceOf(BillerIntegrationException.class)
                    .satisfies(error -> {
                        BillerIntegrationException integrationError = (BillerIntegrationException) error;
                        assertThat(integrationError.failureType())
                                .isEqualTo(BillerIntegrationException.FailureType.CONFIRMED_REJECTION);
                        assertThat(integrationError.providerErrorCode()).isEqualTo("202");
                        assertThat(integrationError.getMessage())
                                .contains("Payment exceeds the bill amount");
                    });
        } finally {
            server.stop(0);
        }
    }

    @Test
    void aquaCoTimeoutIsNotClassifiedAsConfirmedRejection() throws Exception {
        final HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/soap/payment", exchange -> {
            try {
                Thread.sleep(500);
                final byte[] response = "<Envelope><Body><status>success</status></Body></Envelope>"
                        .getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, response.length);
                exchange.getResponseBody().write(response);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();
        try {
            AquaCoAdapter adapter = new AquaCoAdapter(
                    URI.create("http://localhost:" + server.getAddress().getPort()), Duration.ofMillis(100));
            assertThatThrownBy(() -> adapter.pay(new BillerPaymentRequest(
                    "PAY-TIMEOUT", "BILL-TIMEOUT", new BigDecimal("150.00"), "EGP")))
                    .isInstanceOf(BillerIntegrationException.class)
                    .satisfies(error -> {
                        BillerIntegrationException integrationError = (BillerIntegrationException) error;
                        assertThat(integrationError.failureType())
                                .isEqualTo(BillerIntegrationException.FailureType.TIMEOUT);
                        assertThat(integrationError.isConfirmedRejection()).isFalse();
                    });
        } finally {
            server.stop(0);
        }
    }

    @Test
    void connectionFailureIsClassifiedAsTransportError() throws Exception {
        final HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.start();
        final int port = server.getAddress().getPort();
        server.stop(0);
        AquaCoAdapter adapter = new AquaCoAdapter(URI.create("http://localhost:" + port), Duration.ofSeconds(1));
        assertThatThrownBy(() -> adapter.pay(new BillerPaymentRequest(
                "PAY-CONNECTION", "BILL-CONNECTION", new BigDecimal("150.00"), "EGP")))
                .isInstanceOf(BillerIntegrationException.class)
                .satisfies(error -> assertThat(((BillerIntegrationException) error).failureType())
                        .isEqualTo(BillerIntegrationException.FailureType.TRANSPORT_ERROR));
    }

    @Test
    void invalidAdapterInputHasExplicitInvalidRequestClassification() {
        AquaCoAdapter adapter = new AquaCoAdapter(URI.create("http://localhost:8080"), Duration.ofSeconds(1));
        assertThatThrownBy(() -> adapter.inquire(new BillerInquiryRequest("", java.util.Map.of())))
                .isInstanceOf(BillerIntegrationException.class)
                .extracting(error -> ((BillerIntegrationException) error).failureType())
                .isEqualTo(BillerIntegrationException.FailureType.INVALID_REQUEST);
    }

    @Test
    void topUpNetAcceptedIsNotMistakenForCompleted() throws Exception {
        final HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/api/payments", exchange -> {
            exchange.getRequestBody().readAllBytes();
            final byte[] response = "{\"status\":\"accepted\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        try {
            TopUpNetAdapter adapter = new TopUpNetAdapter(
                    URI.create("http://localhost:" + server.getAddress().getPort()), Duration.ofSeconds(2));
            assertThat(adapter.pay(new BillerPaymentRequest("PAY-3", "01000000000",
                    new BigDecimal("100.00"), "EGP")).outcome())
                    .isEqualTo(BillerPaymentResponse.Outcome.ACCEPTED);
        } finally {
            server.stop(0);
        }
    }
    @Test
    void aquaCoRejectsOverpaymentBeforeCallingProvider() {
        AquaCoAdapter adapter = new AquaCoAdapter(URI.create("http://localhost:1"), Duration.ofSeconds(1));

        assertThatThrownBy(() -> adapter.pay(new BillerPaymentRequest(
                "PAY-OVER", "BILL-OVER", new BigDecimal("100.00"),
                new BigDecimal("100.01"), "EGP", null)))
                .isInstanceOf(BillerIntegrationException.class)
                .satisfies(error -> {
                    BillerIntegrationException integrationError = (BillerIntegrationException) error;
                    assertThat(integrationError.failureType())
                            .isEqualTo(BillerIntegrationException.FailureType.CONFIRMED_REJECTION);
                    assertThat(integrationError.providerErrorCode()).isEqualTo("202");
                });
    }

    @Test
    void billerPaymentRequestRejectsAmountsWithMoreThanTwoDecimals() {
        assertThatThrownBy(() -> new BillerPaymentRequest("PAY-SCALE", "BILL-SCALE",
                new BigDecimal("10.00"), new BigDecimal("10.001"), "EGP", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at most two decimal places");
    }

}
