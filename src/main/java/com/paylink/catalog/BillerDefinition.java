package com.paylink.catalog;

import java.util.List;
import java.util.Objects;

/** Catalog entry for an external biller and its services. */
public record BillerDefinition(String code, String name, String protocol,
        boolean active, List<BillerServiceDefinition> services) {
    public BillerDefinition {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(protocol, "protocol");
        services = List.copyOf(services);
    }

    public BillerDefinition withActive(final boolean enabled) {
        return new BillerDefinition(code, name, protocol, enabled, services);
    }
}
