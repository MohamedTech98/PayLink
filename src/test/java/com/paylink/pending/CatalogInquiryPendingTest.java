package com.paylink.pending;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
/**
 * Section 3 of docs/testing/PayLink_Test_Cases.md (Catalog and bill inquiry).
 * Test case skeletons: the scenario of each case is written as Given / When / Then comments and the
 * method is disabled until the production components exist. Remove @Disabled when you implement a case.
 * Credits: templates from Lab 6 (Software Testing, Advanced Software Engineering); oracle: the PayLink brief.
 */
class CatalogInquiryPendingTest {
    @Test
    @Disabled("TC-21: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-21 | FR-7 | boundary: none (normal valid input, no edge)")
    void tc21_listBillersWithTheirInputFields() {
        // Given Customer is Verified and logged in (valid token)
        //   And ElectroCo, AquaCo and TopUpNet are active
        // When the customer lists the billers
        // Then Each biller shows its services and required input fields (ElectroCo: meter number)
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-22: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-22 | FR-6 | boundary: state change active -> disabled")
    void tc22_aDisabledBillerCannotBePaid() {
        // Given Customer is Verified and logged in (valid token)
        //   And Wallet: available 1,000.00 EGP, held 0.00 EGP
        //   And An admin is logged in
        //   And ElectroCo is active
        // When the admin disables ElectroCo, then the customer lists the billers and tries to pay ElectroCo
        // Then Biller not listed
        //   And payment rejected
        //   And no hold
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-23: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-23 | FR-6 | boundary: service bounds 5.00 and 10,000.00 equal the system minimum and maximum")
    void tc23_adminAddsAServiceWithBounds() {
        // Given An admin is logged in
        //   And Biller ElectroCo exists
        // When the admin adds a service with min 5.00 and max 10,000.00
        // Then Service appears in the catalog with those bounds
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-24: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-24 | FR-8, BR-03 | boundary: none (normal valid input, no edge)")
    void tc24_billInquiryShowsAmountFeeAnd() {
        // Given Customer is Verified and logged in (valid token)
        //   And The ElectroCo mock holds meter M1 with a bill of 350.00
        //   And Biller is up and answers within the 10 s timeout
        // When the customer asks for the bill of meter M1
        // Then Response shows amount 350.00, fee 2.50, total 352.50
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-25: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-25 | FR-8 | boundary: a service id that is not in the catalog")
    void tc25_inquiryForAServiceThatDoes() {
        // Given Customer is Verified and logged in (valid token)
        // When the customer requests an inquiry for a service id that does not exist
        // Then Rejected
        //   And no payment created
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-26: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-26 | FR-8 | boundary: none (normal valid input, no edge)")
    void tc26_billerErrorOnInquiry() {
        // Given Customer is Verified and logged in (valid token)
        //   And The ElectroCo mock is set to return an error on inquiry
        // When the customer asks for a bill and the biller returns an error
        // Then Inquiry fails with a clear reason
        //   And no payment, no hold
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

}
