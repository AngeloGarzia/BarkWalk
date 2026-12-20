package com.barkwalk.payment.stripe;

import java.time.Instant;
import java.util.Map;

// Paramètres serveur d'une session Checkout. Aucun champ ne vient du client.
public record CheckoutSessionCreate(
        String idempotencyKey,
        String mode,
        String currency,
        long amountCents,
        String productName,
        String successUrl,
        String cancelUrl,
        String clientReferenceId,
        Map<String, String> metadata,
        Instant expiresAt,
        String locale) {}
