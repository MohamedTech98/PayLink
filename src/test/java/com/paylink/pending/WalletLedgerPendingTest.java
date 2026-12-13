package com.paylink.pending;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
/**
 * Section 2 of docs/testing/PayLink_Test_Cases.md (Wallet, hold and ledger (balances are always derived from ledger entries)).
 * Test case skeletons: the scenario of each case is written as Given / When / Then comments and the
 * method is disabled until the production components exist. Remove @Disabled when you implement a case.
 * Credits: templates from Lab 6 (Software Testing, Advanced Software Engineering); oracle: the PayLink brief.
 */
class WalletLedgerPendingTest {
    @Test
    @Disabled("TC-11: needs Spring Boot + SQL Server (Testcontainers) + mock billers (Phase 2)")
    @DisplayName("TC-11 | FR-4, FR-25 | boundary: none (normal valid input, no edge)")
    void tc11_agentCashTopUpForA() {
        // Given An agent is logged in
        //   And The customer wallet is empty: available 0.00, held 0.00
        // When the agent tops up 200.00 in cash for the customer
        // Then Customer available +200.00
        //   And ledger entry and audit record name the agent
        // TODO: Arrange (Given), Act (When), Assert (Then)
    }

}
