package com.paylink.pending;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.paylink.fees.AgentCommissionService;
import com.paylink.fees.AgentWalletCreditPort;
import com.paylink.fees.CommissionCalculator;
import com.paylink.fees.CommissionRecord;
import com.paylink.fees.CommissionStore;
import java.math.BigDecimal;
import java.util.UUID;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
/**
 * Section 9 of docs/testing/PayLink_Test_Cases.md (Agent payments and commission (decision AMB-04: the customer wallet is charged)).
 * Remaining end-to-end scenarios stay disabled until their full workflows can be tested. Selected
 * service-level cases are implemented here with real assertions against existing production components.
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
    @DisplayName("TC-85 (unit scope) | completed-payment commission is recorded and credited only once")
    void tc85_commissionOnlyAfterCompleted() {
        final UUID paymentId = UUID.randomUUID();
        final UUID agentId = UUID.randomUUID();
        final CommissionStore store = mock(CommissionStore.class);
        final AgentWalletCreditPort walletCredit = mock(AgentWalletCreditPort.class);
        when(store.existsForPayment(paymentId)).thenReturn(false, true);
        final AgentCommissionService service = new AgentCommissionService(
                new CommissionCalculator(new BigDecimal("0.40")), store, walletCredit);

        // The completion handler is invoked only after the payment reaches Completed.
        service.onPaymentCompleted(paymentId, agentId, new BigDecimal("2.50"));
        // A duplicate completion event must not create or credit a second commission.
        service.onPaymentCompleted(paymentId, agentId, new BigDecimal("2.50"));

        final ArgumentCaptor<CommissionRecord> record = ArgumentCaptor.forClass(CommissionRecord.class);
        verify(store).save(record.capture());
        assertThat(record.getValue().paymentId()).isEqualTo(paymentId);
        assertThat(record.getValue().agentId()).isEqualTo(agentId);
        assertThat(record.getValue().commissionAmount()).isEqualByComparingTo("1.00");
        verify(walletCredit).creditAvailable(agentId, new BigDecimal("1.00"),
                "PAYMENT-COMMISSION-" + paymentId);
    }

    @Test
    @DisplayName("TC-86 (unit scope) | a payment without an agent creates no commission")
    void tc86_noAgentNoCommission() {
        final CommissionStore store = mock(CommissionStore.class);
        final AgentWalletCreditPort walletCredit = mock(AgentWalletCreditPort.class);
        final AgentCommissionService service = new AgentCommissionService(
                new CommissionCalculator(new BigDecimal("0.40")), store, walletCredit);

        service.onPaymentCompleted(UUID.randomUUID(), null, new BigDecimal("2.50"));

        verifyNoInteractions(store, walletCredit);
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
