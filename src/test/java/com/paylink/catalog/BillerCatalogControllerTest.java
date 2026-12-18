package com.paylink.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class BillerCatalogControllerTest {
    @Test
    void exposesOnlyActiveBillersAndServices() {
        final BillerCatalogService catalog = new BillerCatalogService();
        final BillerCatalogController controller = new BillerCatalogController(catalog);

        assertThat(controller.listActiveBillers()).extracting(BillerDefinition::code)
                .contains("ELECTROCO", "AQUACO", "TOPUPNET");
        catalog.setServiceActive("ELECTROCO", "ELECTRICITY", false);
        assertThat(controller.listActiveServices("ELECTROCO")).isEmpty();
    }

    @Test
    void returnsNotFoundForUnknownOrDisabledBiller() {
        final BillerCatalogService catalog = new BillerCatalogService();
        final BillerCatalogController controller = new BillerCatalogController(catalog);
        catalog.setBillerActive("AQUACO", false);

        assertThatThrownBy(() -> controller.listActiveServices("AQUACO"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(error -> ((ResponseStatusException) error).getStatusCode().value())
                .isEqualTo(404);
    }
}
