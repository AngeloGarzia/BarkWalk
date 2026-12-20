package com.barkwalk.payment.stripe;

// Seul point d'accès à Stripe : création et expiration de sessions Checkout.
public interface StripeGateway {

    CheckoutSessionCreated createCheckoutSession(CheckoutSessionCreate command);

    void expireSession(String sessionId);
}
