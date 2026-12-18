package com.paylink.payment.persistence;

import com.paylink.accounts.AccountService;
import com.paylink.fraud.AccountBlocker;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Bridges the automatic fraud block action to Member 1's audited account service. */
@Component
public class AccountServiceBlockerAdapter implements AccountBlocker {

    private final AccountService accounts;

    public AccountServiceBlockerAdapter(final AccountService accounts) {
        this.accounts = accounts;
    }

    @Override
    public void blockUntil(final String accountId, final Instant blockedUntil) {
        accounts.blockAccount(UUID.fromString(accountId), "VELOCITY_EXCEEDED", blockedUntil, null);
    }
}
