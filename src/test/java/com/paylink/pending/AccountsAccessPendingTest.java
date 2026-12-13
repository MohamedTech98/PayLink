package com.paylink.pending;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
/**
 * Section 1 of docs/testing/PayLink_Test_Cases.md (Accounts and access (decision AMB-03: phone and password, token, four roles)).
 * Test case skeletons: the scenario of each case is written as Given / When / Then comments and the
 * method is disabled until the production components exist. Remove @Disabled when you implement a case.
 * Credits: templates from Lab 6 (Software Testing, Advanced Software Engineering); oracle: the PayLink brief.
 */
class AccountsAccessPendingTest {
    @Test
    @Disabled("TC-01: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-01 | FR-1, AMB-03 | boundary: none (normal valid input, no edge)")
    void tc01_registerANewCustomer() {
        // Given No account exists for phone 01012345678
        //   And The password follows the password rule (AMB-03)
        // When the visitor registers with phone 01012345678 and a valid password
        // Then Account created
        //   And role Customer
        //   And verification level Basic
        //   And one wallet with available 0.00 and held 0.00
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-02: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-02 | FR-1 | boundary: uniqueness edge: the second registration of the same phone")
    void tc02_registerTwiceWithTheSamePhone() {
        // Given An account already exists for phone 01012345678
        // When the visitor registers again with phone 01012345678
        // Then Rejected
        //   And still exactly one account for that phone
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-03: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-03 | AMB-03 | boundary: none (normal valid input, no edge)")
    void tc03_loginWithTheCorrectPassword() {
        // Given A customer account exists (phone 01012345678, password P)
        // When the customer logs in with the correct password and calls a protected endpoint with the token
        // Then Token returned
        //   And token accepted on a protected endpoint
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-04: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-04 | AMB-03 | boundary: password differs from the stored one (even by one character)")
    void tc04_loginWithAWrongPassword() {
        // Given A customer account exists (phone 01012345678, password P)
        // When the customer logs in with a wrong password
        // Then Rejected
        //   And no token issued
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-05: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-05 | AMB-03 | boundary: token missing (edge of authentication)")
    void tc05_protectedEndpointWithoutAToken() {
        // Given The system is running
        //   And The request carries no token
        // When a caller requests a protected endpoint without a token
        // Then 401 Unauthorized
        //   And nothing changed
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-06: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-06 | FR-6, AMB-03 | boundary: role Customer is one level below the required role Admin")
    void tc06_customerCallsAnAdminEndpoint() {
        // Given Customer is Verified and logged in (valid token)
        //   And The endpoint 'add biller' requires the Admin role
        // When the customer calls the add-biller endpoint with the customer token
        // Then 403 Forbidden
        //   And no biller created
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-07: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-07 | FR-2, BR-01 | boundary: level change Basic -> Verified moves the daily limit from 5,000.00 to 30,000.00")
    void tc07_upgradeBasicToVerifiedRaisesThe() {
        // Given A Basic customer exists (daily limit 5,000.00)
        //   And An admin is logged in
        // When the admin upgrades the customer to Verified and the daily limit is read
        // Then Daily limit changes from 5,000.00 to 30,000.00
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

}
