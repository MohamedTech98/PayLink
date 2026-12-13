package com.paylink.pending;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
/**
 * Section 12 of docs/testing/PayLink_Test_Cases.md (Reconciliation).
 * Test case skeletons: the scenario of each case is written as Given / When / Then comments and the
 * method is disabled until the production components exist. Remove @Disabled when you implement a case.
 * Credits: templates from Lab 6 (Software Testing, Advanced Software Engineering); oracle: the PayLink brief.
 */
class ReconciliationPendingTest {
    @Test
    @Disabled("TC-97: needs the docker compose stack: application, database, mock billers (Phase 2)")
    @DisplayName("TC-97 | HC-7, FR-26 | boundary: status mismatch: Failed in PayLink, paid at the biller")
    void tc97_settlementListsAPaymentPaylinkHas() {
        // Given Payment P1 is Failed in PayLink
        //   And The biller's settlement CSV lists P1 as paid
        // When the nightly reconciliation reads the settlement file
        // Then Difference flagged in the report for support
        //   And payment state unchanged
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-98: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-98 | FR-26 | boundary: payment missing at the biller")
    void tc98_completedPaymentMissingFromTheFile() {
        // Given Payment P1 is Completed in PayLink
        //   And The settlement CSV does not list P1
        // When the nightly reconciliation reads the settlement file
        // Then Difference flagged
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-99: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-99 | FR-26 | boundary: zero differences")
    void tc99_fileAndPaylinkAgree() {
        // Given PayLink and the settlement CSV agree on every payment
        // When the nightly reconciliation reads the settlement file
        // Then Report has no differences
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-100: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-100 | SM-7, SM-8, FR-26 | boundary: the two reconciliation rules of the life cycle (SM-7 and SM-8)")
    void tc100_unknownPaymentsResolvedByTheFile() {
        // Given Unknown payment U1 is listed in the settlement file
        //   And Unknown payment U2 is not listed
        // When the nightly reconciliation reads the settlement file
        // Then First becomes Completed
        //   And second becomes Failed
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

}
