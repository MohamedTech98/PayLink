package com.paylink.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

class BillerCatalogServiceTest {
    private final BillerCatalogService catalog = new BillerCatalogService();

    @Test
    void seedsRequiredBillersAndOnlyListsEnabledOnes() {
        assertThat(catalog.listActiveBillers()).extracting(BillerDefinition::code)
                .contains("ELECTROCO", "AQUACO", "TOPUPNET");
        catalog.setBillerActive("AQUACO", false);
        assertThat(catalog.listActiveBillers()).extracting(BillerDefinition::code).doesNotContain("AQUACO");
    }

    @Test
    void rejectsDisabledBillerOrService() {
        catalog.setServiceActive("ELECTROCO", "ELECTRICITY", false);
        assertThatThrownBy(() -> catalog.requireActiveService("ELECTROCO", "ELECTRICITY"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void exposesRequiredInputFieldsAndServiceAmountLimits() {
        final BillerServiceDefinition service = catalog.requireActiveService("ELECTROCO", "ELECTRICITY");
        assertThat(service.requiredInputFields()).containsExactly("meterNumber");
        assertThat(service.minimumAmount()).isEqualByComparingTo("5.00");
        assertThat(service.maximumAmount()).isEqualByComparingTo("10000.00");
    }

    @Test
    void retrievesActiveBillerAndRejectsDisabledBiller() {
        assertThat(catalog.requireActiveBiller("ELECTROCO").name()).isEqualTo("ElectroCo");
        catalog.setBillerActive("ELECTROCO", false);
        assertThatThrownBy(() -> catalog.requireActiveBiller("ELECTROCO"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void topUpNetHasItsConfiguredFiveThousandPoundMaximum() {
        assertThat(catalog.requireActiveService("TOPUPNET", "MOBILE").maximumAmount())
                .isEqualByComparingTo("5000.00");
    }

    @Test
    void isRegisteredAsOneSpringManagedCatalogBean() {
        try (AnnotationConfigApplicationContext context =
                new AnnotationConfigApplicationContext(BillerCatalogService.class)) {
            assertThat(context.getBeansOfType(BillerCatalogService.class)).hasSize(1);
            assertThat(context.getBean(BillerCatalogService.class))
                    .isSameAs(context.getBean(BillerCatalogService.class));
        }
    }
    @Test
    void rejectsCatalogDefinitionsWithBlankServiceMetadata() {
        final BillerDefinition invalid = new BillerDefinition("TESTCO", "TestCo", "REST", true,
                java.util.List.of(new BillerServiceDefinition("", "Test service", "ELECTRICITY",
                        new java.math.BigDecimal("1.00"), new java.math.BigDecimal("10.00"),
                        java.util.List.of("account"), true)));

        assertThatThrownBy(() -> catalog.addOrReplace(invalid))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Service code, name and type are required");
        assertThat(catalog.find("TESTCO")).isEmpty();
    }

    @Test
    void activeBillerListingDoesNotExposeDisabledServices() {
        catalog.setServiceActive("ELECTROCO", "ELECTRICITY", false);

        final BillerDefinition electro = catalog.listActiveBillers().stream()
                .filter(biller -> biller.code().equals("ELECTROCO")).findFirst().orElseThrow();
        assertThat(electro.services()).isEmpty();
    }

}
