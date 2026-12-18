package com.paylink.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BillerAdapterFactoryTest {
    @Test
    void resolvesAdaptersWithoutCallerKnowingTheirConcreteTypes() {
        final BillerPort electro = new ElectroCoAdapter(URI.create("http://localhost:8081"),
                Duration.ofSeconds(10), "test-secret");
        final BillerAdapterFactory factory = new BillerAdapterFactory(Map.of("ELECTROCO", electro));

        assertThat(factory.getAdapter("electroco")).isSameAs(electro);
        assertThatThrownBy(() -> factory.getAdapter("unknown"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
