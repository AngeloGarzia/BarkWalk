package com.barkwalk.payment.stripe;

// Seul point d'accès à Stripe : sessions Checkout et remboursements.
public interface StripeGateway {

    CheckoutSessionCreated createCheckoutSession(CheckoutSessionCreate command);

    void expireSession(String sessionId);

    void refundPaymentIntent(String paymentIntentId, String idempotencyKey);
}
