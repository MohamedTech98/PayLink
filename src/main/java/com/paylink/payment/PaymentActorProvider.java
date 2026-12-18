package com.paylink.payment;

/** Member 1 authentication adapter: returns the verified actor from the current security context. */
@FunctionalInterface
public interface PaymentActorProvider {
    PaymentActor currentActor();
}
