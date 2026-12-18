package com.paylink.fraud;

/**
 * Rejects a payment when the account is blocked (FR-21): either its status is Blocked,
 * or a temporary block (blocked_until) has not expired yet. A block ends exactly at
 * blocked_until, as in {@link VelocityRule}.
 */
public class AccountStatusCheckHandler implements FraudCheckHandler {

    @Override
    public FraudCheckResult check(final FraudCheckContext context) {
        if (context.accountBlocked()) {
            return FraudCheckResult.reject(RejectReason.ACCOUNT_BLOCKED);
        }
        if (context.blockedUntil() != null && context.now().isBefore(context.blockedUntil())) {
            return FraudCheckResult.reject(RejectReason.ACCOUNT_BLOCKED);
        }
        return FraudCheckResult.pass();
    }
}
