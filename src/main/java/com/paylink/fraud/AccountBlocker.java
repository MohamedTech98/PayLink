package com.paylink.fraud;

import java.time.Instant;

/**
 * Contract requested from Member 1 (Accounts and Audit Log): store a temporary block on the
 * account, that is, set blocked_until. The fraud module never writes account data itself.
 *
 * <p>Audit responsibility (owned by Member 1, not by the fraud module): AC-19.6 and AMB-08 step 6
 * require an audit record when a velocity block starts, and AMB-28 requires it in the same
 * transaction as the change. So the implementation of {@link #blockUntil} must write the audit
 * record together with blocked_until: the actor is the system, the account is {@code accountId},
 * the time is when the block is applied, and the reason is the velocity rule
 * (VELOCITY_EXCEEDED, until {@code blockedUntil}). The only caller is
 * {@link VelocityCheckHandler}, which calls it once per velocity rejection and writes no audit
 * itself; there is no separate audit service in the fraud module.
 */
public interface AccountBlocker {

    void blockUntil(String accountId, Instant blockedUntil);
}
