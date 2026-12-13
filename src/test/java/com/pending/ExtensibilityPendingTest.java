package com.paylink.pending;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
/**
 * Section 14 of docs/testing/PayLink_Test_Cases.md (Extensibility).
 * Test case skeletons: the scenario of each case is written as Given / When / Then comments and the
 * method is disabled until the production components exist. Remove @Disabled when you implement a case.
 * Credits: templates from Lab 6 (Software Testing, Advanced Software Engineering); oracle: the PayLink brief.
 */
class ExtensibilityPendingTest {
    @Test
    @Disabled("TC-105: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-105 | HC-8, NFR Modifiability | boundary: files outside the Biller Integration module are unchanged")
    void tc105_addANewBillerWithoutChanging() {
        // Given A new biller 'NewCo' with a mock server is available
        //   And Only one new adapter and one configuration entry are added
        // When a payment is made to the new biller
        // Then A payment to the new biller completes
        //   And no file in other modules changed (checked by diff in CI)
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

}
