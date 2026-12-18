package com.paylink.fraud;

/**
 * One rule of the fraud chain. Returns a passed result, or a rejection with a reason.
 */
public interface FraudCheckHandler {

    FraudCheckResult check(FraudCheckContext context);
}
