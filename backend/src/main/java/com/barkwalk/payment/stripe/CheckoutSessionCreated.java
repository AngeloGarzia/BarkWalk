package com.barkwalk.payment.stripe;

import java.time.Instant;

public record CheckoutSessionCreated(String sessionId, String url, Instant expiresAt) {}
