package com.paylink.payment;

import java.util.Objects;
import java.util.UUID;

/** Authenticated actor resolved by the shared authentication module. */
public record PaymentActor(UUID id, Role role) {
    public enum Role {
        CUSTOMER,
        AGENT,
        SUPPORT,
        ADMIN
    }

    public PaymentActor {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(role, "role");
    }
}
