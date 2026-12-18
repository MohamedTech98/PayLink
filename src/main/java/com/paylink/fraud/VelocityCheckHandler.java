package com.paylink.fraud;

/**
 * Velocity rule of FR-19 (AMB-08): the 6th attempt within 60 seconds is rejected with
 * VELOCITY_EXCEEDED and the account is blocked for 10 minutes.
 *
 * <p>Call it once per NEW payment attempt only; an idempotent replay must be answered before the
 * chain runs, so that it is not counted. While the account is blocked the attempt is rejected with
 * ACCOUNT_BLOCKED and is not counted.
 *
 * <p>Limitation: {@link VelocityRule} keeps its attempts in memory, so this handler is a rule-level
 * implementation for one application instance. It is not persistent or shared between instances.
 * The production check must count the persisted payments instead (see AMB-08).
 */
public class VelocityCheckHandler implements FraudCheckHandler {

    private final VelocityRule rule;
    private final AccountBlocker accountBlocker;

    public VelocityCheckHandler(final VelocityRule rule, final AccountBlocker accountBlocker) {
        this.rule = rule;
        this.accountBlocker = accountBlocker;
    }

    @Override
    public FraudCheckResult check(final FraudCheckContext context) {
        if (isBlocked(context)) {
            return FraudCheckResult.reject(RejectReason.ACCOUNT_BLOCKED);
        }

        final VelocityDecision decision = rule.evaluate(context.accountId(), context.now());
        if (decision.allowed()) {
            return FraudCheckResult.pass();
        }
        accountBlocker.blockUntil(context.accountId(), decision.blockedUntil());
        return FraudCheckResult.reject(RejectReason.VELOCITY_EXCEEDED);
    }

    private boolean isBlocked(final FraudCheckContext context) {
        return context.accountBlocked()
                || context.blockedUntil() != null && context.now().isBefore(context.blockedUntil());
    }
}
