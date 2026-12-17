package com.paylink.wallet;

import com.paylink.accounts.persistence.UserEntity;
import com.paylink.accounts.persistence.UserRepository;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class AgentCashTopUpStrategy implements TopUpMethodStrategy {

    public static final String METHOD_CODE = "AGENT_CASH";

    private final UserRepository userRepository;

    public AgentCashTopUpStrategy(final UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public String methodCode() {
        return METHOD_CODE;
    }

    @Override
    public void validate(final BigDecimal amount, final String reference) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Top-up amount must be greater than zero");
        }
    }

    @Override
    public void validate(final BigDecimal amount, final String reference, final UUID processedByAgentId) {
        validate(amount, reference);
        if (processedByAgentId == null) {
            throw new IllegalArgumentException("agentId is required for AGENT_CASH top-ups");
        }
        final Optional<UserEntity> actor = userRepository.findById(processedByAgentId);
        if (actor.isEmpty() || !"AGENT".equalsIgnoreCase(actor.get().getRole())) {
            throw new IllegalArgumentException("processedByAgentId must belong to an AGENT user");
        }
    }
}
