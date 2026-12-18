package com.paylink.payment;

import java.security.Principal;
import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Adapts the servlet container's authenticated Principal and roles to PaymentActor.
 * It deliberately does not read identity or role from request headers/body. Until Member 1
 * installs authentication, this provider fails closed with HTTP 401.
 */
@Component
public class ServletPaymentActorProvider implements PaymentActorProvider {

    private final HttpServletRequest request;

    public ServletPaymentActorProvider(final HttpServletRequest request) {
        this.request = request;
    }

    @Override
    public PaymentActor currentActor() {
        final Principal principal = request.getUserPrincipal();
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        final UUID actorId;
        try {
            actorId = UUID.fromString(principal.getName());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Authenticated principal name must be the user's UUID", exception);
        }
        if (request.isUserInRole("CUSTOMER") || request.isUserInRole("ROLE_CUSTOMER")) {
            return new PaymentActor(actorId, PaymentActor.Role.CUSTOMER);
        }
        if (request.isUserInRole("AGENT") || request.isUserInRole("ROLE_AGENT")) {
            return new PaymentActor(actorId, PaymentActor.Role.AGENT);
        }
        if (request.isUserInRole("SUPPORT") || request.isUserInRole("ROLE_SUPPORT")) {
            return new PaymentActor(actorId, PaymentActor.Role.SUPPORT);
        }
        if (request.isUserInRole("ADMIN") || request.isUserInRole("ROLE_ADMIN")) {
            return new PaymentActor(actorId, PaymentActor.Role.ADMIN);
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Authenticated user has no PayLink role");
    }
}
