package com.paylink.payment.persistence;

import com.paylink.accounts.VerificationLevel;
import com.paylink.accounts.persistence.UserEntity;
import com.paylink.accounts.persistence.UserRepository;
import com.paylink.payment.PaymentExecutionContext;
import com.paylink.payment.PaymentExecutionContextProvider;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Loads payment risk context from Member 1's persisted account record, never from request fields. */
@Component
public class UserPaymentExecutionContextAdapter implements PaymentExecutionContextProvider {

    private final UserRepository users;

    public UserPaymentExecutionContextAdapter(final UserRepository users) {
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentExecutionContext loadForPayment(final UUID customerId) {
        final UserEntity user = users.findById(customerId)
                .orElseThrow(() -> new IllegalArgumentException("Customer account does not exist"));
        final String rawLevel = user.getVerificationLevel();
        final VerificationLevel level;
        try {
            level = VerificationLevel.valueOf(rawLevel.toUpperCase(Locale.ROOT));
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Customer has an unsupported verification level", exception);
        }
        final Instant now = Instant.now();
        final boolean explicitlyBlocked = "BLOCKED".equalsIgnoreCase(user.getAccountStatus());
        final boolean temporarilyBlocked = user.getBlockedUntil() != null && user.getBlockedUntil().isAfter(now);
        return new PaymentExecutionContext(customerId, level, explicitlyBlocked || temporarilyBlocked,
                user.getBlockedUntil());
    }
}
