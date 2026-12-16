package com.paylink.pending;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
/**
 * Section 9 of docs/testing/PayLink_Test_Cases.md (Agent payments and commission (decision AMB-04: the customer wallet is charged)).
 * Test case skeletons: the scenario of each case is written as Given / When / Then comments and the
 * method is disabled until the production components exist. Remove @Disabled when you implement a case.
 * Credits: templates from Lab 6 (Software Testing, Advanced Software Engineering); oracle: the PayLink brief.
 */
class AgentCommissionPendingTest {
    @Test
    @Disabled("TC-81: needs the docker compose stack: application, database, mock billers (Phase 2)")
    @DisplayName("TC-81 | FR-17, BR-07, AMB-04 | boundary: none (normal valid input, no edge)")
    void tc81_agentPaysElectricityForACustomer() {
        // Given An agent is logged in; agent wallet 0.00
        //   And Customer wallet: available 1,000.00 EGP
        //   And ElectroCo bill 350.00, fee 2.50 (AMB-04)
        //   And Biller is up and answers within the 10 s timeout
        // When the agent pays the electricity bill of 350.00 for the customer
        // Then Customer wallet charged 352.50
        //   And payment shows the agent
        //   And on Completed the agent wallet gets +1.00 (40% of 2.50)
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-84: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-84 | BR-07 | boundary: none (normal valid input, no edge)")
    void tc84_noCommissionOnAFailedPayment() {
        // Given An agent payment is SentToBiller (funds held)
        //   And The biller refuses the payment
        // When the agent payment ends Failed
        // Then No commission entry
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-85: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-85 | BR-07, SM-7 | boundary: the moment of commission: only at Completed")
    void tc85_commissionOnlyAfterCompleted() {
        // Given An agent payment is Unknown (funds held)
        //   And Later the biller confirms the payment
        // When the agent payment goes Unknown and later Completed
        // Then No commission while Unknown
        //   And exactly one commission after Completed
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-86: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-86 | BR-07 | boundary: none (normal valid input, no edge)")
    void tc86_noAgentNoCommission() {
        // Given Customer is Verified and logged in (valid token)
        //   And Wallet: available 1,000.00 EGP, held 0.00 EGP
        //   And Biller is up and answers within the 10 s timeout
        // When the customer pays without an agent
        // Then No commission entry
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

    @Test
    @Disabled("TC-87: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-87 | FR-17, AMB-03 | boundary: role Agent is below the required role Admin")
    void tc87_agentTokenOnAnAdminEndpoint() {
        // Given An agent is logged in
        // When the agent calls an admin endpoint with the agent token
        // Then 403 Forbidden
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

}
