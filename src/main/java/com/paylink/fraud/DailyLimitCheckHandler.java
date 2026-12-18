package com.paylink.fraud;

import com.paylink.accounts.VerificationLevel;
import com.paylink.payment.PaymentStatus;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.Set;

/**
 * Applies the daily limit both as a low-level limit-policy handler and as a fraud-chain handler.
 * The fraud-chain mode loads the already-paid bill amount for the current Cairo calendar day.
 */
class DailyLimitCheckHandler implements LimitCheckHandler, FraudCheckHandler {

    private static final Set<PaymentStatus> COUNTED_STATUSES = Set.of(
            PaymentStatus.FUNDS_HELD,
            PaymentStatus.SENT_TO_BILLER,
            PaymentStatus.UNKNOWN,
            PaymentStatus.COMPLETED);

    private final LimitPolicy policy;
    private final PaidAmountProvider paidAmounts;

    /** Creates the handler used internally by {@link LimitPolicy}. */
    DailyLimitCheckHandler() {
        this.policy = null;
        this.paidAmounts = null;
    }

    /** Creates the fraud-chain handler backed by persisted payment totals. */
    DailyLimitCheckHandler(final LimitPolicy policy, final PaidAmountProvider paidAmounts) {
        if (policy == null || paidAmounts == null) {
            throw new IllegalArgumentException("policy and paidAmounts must not be null");
        }
        this.policy = policy;
        this.paidAmounts = paidAmounts;
    }

    @Override
    public Optional<LimitDecision> check(
            final VerificationLevel level,
            final BigDecimal amount,
            final BigDecimal paidToday,
            final LimitConfig config) {
        final BigDecimal dailyLimit;
        if (level == VerificationLevel.BASIC) {
            dailyLimit = config.basicDailyLimit();
        } else {
            dailyLimit = config.verifiedDailyLimit();
        }
        if (paidToday.add(amount).compareTo(dailyLimit) > 0) {
            return Optional.of(new LimitDecision(false, RejectReason.DAILY_LIMIT_EXCEEDED));
        }
        return Optional.empty();
    }

    @Override
    public FraudCheckResult check(final FraudCheckContext context) {
        if (policy == null || paidAmounts == null) {
            throw new IllegalStateException(
                    "A LimitPolicy and PaidAmountProvider are required for fraud-chain checks");
        }
        final DayWindow cairoDay = CairoDay.windowContaining(context.now());
        final BigDecimal paidToday = paidAmounts.sumBillAmounts(
                context.accountId(), cairoDay, COUNTED_STATUSES);
        final LimitDecision decision = policy.check(
                context.verificationLevel(), context.billAmount(), paidToday);
        if (decision.allowed()) {
            return FraudCheckResult.pass();
        }
        return FraudCheckResult.reject(decision.reason());
    }
}
