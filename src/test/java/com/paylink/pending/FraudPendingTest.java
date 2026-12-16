package com.paylink.pending;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
/**
 * Section 5 of docs/testing/PayLink_Test_Cases.md (Payment limits and fraud checks (decision AMB-02: limits apply to the bill amount, not the fee)).
 * Test case skeletons: the scenario of each case is written as Given / When / Then comments and the
 * method is disabled until the production components exist. Remove @Disabled when you implement a case.
 * Credits: templates from Lab 6 (Software Testing, Advanced Software Engineering); oracle: the PayLink brief.
 */
class FraudPendingTest {
    @Test
    @Disabled("TC-55: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-55 | FR-21 | boundary: state change active -> blocked")
    void tc55_aBlockedAccountCannotPay() {
        // Given Customer is Verified and logged in (valid token)
        //   And Wallet: available 1,000.00 EGP, held 0.00 EGP
        //   And A support employee is logged in
        // When support blocks the account, then the customer tries to pay and to view the wallet
        // Then Rejected
        //   And no hold
        //   And wallet still viewable
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-56: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-56 | FR-21 | boundary: state change blocked -> active")
    void tc56_anUnblockedAccountCanPayAgain() {
        // Given Customer is Verified and logged in (valid token)
        //   And Wallet: available 1,000.00 EGP, held 0.00 EGP
        //   And A support employee is logged in
        //   And The account is blocked
        // When support unblocks the account, then the customer pays
        // Then Accepted
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-57: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-57 | SM-2 | boundary: the rejection happens before the hold")
    void tc57_aFraudRejectionLeavesNoTrace() {
        // Given Customer is Verified and logged in (valid token)
        //   And Wallet: available 1,000.00 EGP, held 0.00 EGP
        //   And A payment of 4.99 will be rejected by the amount rule
        // When a payment is rejected by a fraud rule
        // Then Status Rejected
        //   And no ledger entry
        //   And available unchanged
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

}
