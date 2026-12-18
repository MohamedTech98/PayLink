package com.paylink.integration;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;

/** Shared HTTP transport helper; subclasses own their wire formats. */
abstract class AbstractHttpBillerAdapter implements BillerPort {
    protected final URI baseUri;
    private final Supplier<Duration> timeoutSupplier;
    private final ConcurrentMap<Duration, HttpClient> clientsByConnectTimeout = new ConcurrentHashMap<>();

    protected AbstractHttpBillerAdapter(final URI baseUri, final Duration timeout) {
        this(baseUri, () -> timeout);
    }

    protected AbstractHttpBillerAdapter(final URI baseUri, final Supplier<Duration> timeoutSupplier) {
        this.baseUri = Objects.requireNonNull(baseUri, "baseUri");
        this.timeoutSupplier = Objects.requireNonNull(timeoutSupplier, "timeoutSupplier");
    }

    protected String post(final String path, final String contentType, final String body,
            final java.util.Map<String, String> headers) {
        try {
            final Duration timeout = timeoutSupplier.get();
            if (timeout == null || timeout.isZero() || timeout.isNegative()) {
                throw new IllegalStateException("Biller HTTP timeout must be positive");
            }
            final HttpClient client = clientsByConnectTimeout.computeIfAbsent(timeout,
                    configuredTimeout -> HttpClient.newBuilder().connectTimeout(configuredTimeout).build());
            final HttpRequest.Builder builder = HttpRequest.newBuilder(baseUri.resolve(path))
                    .timeout(timeout).header("Content-Type", contentType)
                    .POST(HttpRequest.BodyPublishers.ofString(body));
            headers.forEach(builder::header);
            final HttpResponse<String> response = client.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                final int status = response.statusCode();
                final BillerIntegrationException.FailureType type;
                if (status >= 400 && status < 500) {
                    type = BillerIntegrationException.FailureType.INVALID_REQUEST;
                } else {
                    type = BillerIntegrationException.FailureType.UNKNOWN_OUTCOME;
                }
                throw new BillerIntegrationException(type, Integer.toString(status),
                        billerCode() + " returned HTTP " + status);
            }
            return response.body();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new BillerIntegrationException(BillerIntegrationException.FailureType.UNKNOWN_OUTCOME,
                    null, billerCode() + " request interrupted; payment outcome is unknown", exception);
        } catch (HttpTimeoutException exception) {
            throw new BillerIntegrationException(BillerIntegrationException.FailureType.TIMEOUT,
                    null, billerCode() + " request timed out; payment outcome is unknown", exception);
        } catch (IOException exception) {
            throw new BillerIntegrationException(BillerIntegrationException.FailureType.TRANSPORT_ERROR,
                    null, billerCode() + " transport failed; payment outcome may be unknown", exception);
        }
    }

    protected static String required(final String value, final String name) {
        if (value == null || value.isBlank()) {
            throw new BillerIntegrationException(BillerIntegrationException.FailureType.INVALID_REQUEST,
                    name + " is required");
        }
        return value;
    }
}
