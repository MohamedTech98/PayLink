package com.paylink.integration;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Factory that resolves a configured adapter without exposing protocol details to callers. */
public final class BillerAdapterFactory {
    private final Map<String, BillerPort> adapters;

    public BillerAdapterFactory(final Map<String, BillerPort> adapters) {
        Objects.requireNonNull(adapters, "adapters");
        final Map<String, BillerPort> normalized = new HashMap<>();
        adapters.forEach((code, adapter) -> {
            final String key = Objects.requireNonNull(code).trim().toUpperCase(Locale.ROOT);
            if (key.isEmpty()) {
                throw new IllegalArgumentException("Biller adapter code must not be blank");
            }
            if (normalized.putIfAbsent(key, Objects.requireNonNull(adapter)) != null) {
                throw new IllegalArgumentException("Duplicate biller adapter code: " + key);
            }
        });
        this.adapters = Map.copyOf(normalized);
    }

    public BillerPort getAdapter(final String billerCode) {
        Objects.requireNonNull(billerCode, "billerCode");
        final BillerPort adapter = adapters.get(billerCode.trim().toUpperCase(Locale.ROOT));
        if (adapter == null) {
            throw new IllegalArgumentException("No adapter configured for biller: " + billerCode);
        }
        return adapter;
    }
}
