package com.paylink.fees;

import java.math.BigDecimal;
import org.springframework.context.annotation.Bean;
import com.paylink.shared.config.SystemConfigService;
import org.springframework.context.annotation.Configuration;

/** Creates the fee engine from externalized rules; production values can be overridden by env vars. */
@Configuration
public class FeeModuleConfiguration {
    @Bean
    public CommissionCalculator commissionCalculator(final SystemConfigService config) {
        return new CommissionCalculator(() -> config.getDecimal("commission.agent_rate", new BigDecimal("0.40")));
    }
    @Bean
    public AgentCommissionService agentCommissionService(
            final CommissionCalculator calculator,
            final CommissionStore commissionStore,
            final AgentWalletCreditPort walletCredit) {
        return new AgentCommissionService(calculator, commissionStore, walletCredit);
    }
}
