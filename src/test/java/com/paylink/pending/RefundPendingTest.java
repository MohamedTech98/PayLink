package com.paylink.pending;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
/**
 * Section 11 of docs/testing/PayLink_Test_Cases.md (Failed-payment release and customer refund).
 * Test case skeletons: the scenario of each case is written as Given / When / Then comments and the
 * method is disabled until the production components exist. Remove @Disabled when you implement a case.
 * Credits: templates from Lab 6 (Software Testing, Advanced Software Engineering); oracle: the PayLink brief.
 */
class RefundPendingTest {
    @Test
    @Disabled("TC-93: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-93 | SM-9, FR-12 | boundary: order of steps: Failed, Release, Refunded, notification")
    void tc93_failedPaymentIsReleasedAndRefunded() {
        // Given Payment P1 is Failed with a hold of 352.50 (wallet 647.50 / 352.50)
        // When the failed payment P1 is released
        // Then Order is Failed, Release ledger entry, Refunded, then notification
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-94: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-94 | SM-9, FR-12 | boundary: the crash point between the two writes")
    void tc94_crashBetweenTheReleaseAndThe() {
        // Given Payment P1 is Failed with a hold of 352.50
        //   And A crash is injected between the Release entry and the status change
        // When the system crashes between the Release entry and the Refunded status
        // Then Both happen or neither
        //   And funds are never released without the state change
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-95: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-95 | FR-27, AMB-12 | boundary: none (normal valid input, no edge)")
    void tc95_customerRequestsARefundOfA() {
        // Given Customer is Verified and logged in (valid token)
        //   And Payment P1 of 352.50 is Completed
        // When the customer requests a refund of P1
        // Then Refund record Requested
        //   And payment stays Completed (AMB-12)
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-96: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-96 | FR-27 | boundary: role Support allowed, role Customer refused")
    void tc96_supportApprovesTheRefundACustomer() {
        // Given A support employee is logged in
        //   And A Requested refund R1 of 352.50 exists
        //   And A customer token exists
        // When support approves R1 and a customer tries to approve another refund
        // Then Support approval adds a Refund ledger entry
        //   And customer attempt gets 403
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

}
