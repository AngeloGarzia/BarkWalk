package com.barkwalk.payment.stripe;

import com.stripe.exception.StripeException;
import com.stripe.model.Refund;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.param.RefundCreateParams;
import com.stripe.param.checkout.SessionCreateParams;
import java.time.Instant;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

// Implémentation stripe-java. La clé n'est jamais journalisée.
@Component
public class StripeGatewayImpl implements StripeGateway {
    private static final Logger log = LoggerFactory.getLogger(StripeGatewayImpl.class);

    private final String apiKey;

    public StripeGatewayImpl(
            @Value("${stripe.api-key:${barkwalk.stripe.api-key:}}") String apiKey) {
        this.apiKey = apiKey;
    }

    @Override
    public CheckoutSessionCreated createCheckoutSession(CheckoutSessionCreate command) {
        requireApiKey();
        try {
            SessionCreateParams.Builder builder = SessionCreateParams.builder()
                    .setMode(modeOf(command.mode()))
                    .setSuccessUrl(command.successUrl())
                    .setCancelUrl(command.cancelUrl())
                    .setClientReferenceId(command.clientReferenceId())
                    .setLocale(SessionCreateParams.Locale.FR)
                    .setExpiresAt(command.expiresAt().getEpochSecond())
                    .addLineItem(lineItem(command));
            putMetadata(builder, command.metadata());
            RequestOptions options = RequestOptions.builder()
                    .setApiKey(apiKey)
                    .setIdempotencyKey(command.idempotencyKey())
                    .build();
            Session session = Session.create(builder.build(), options);
            Instant expires = session.getExpiresAt() == null
                    ? command.expiresAt()
                    : Instant.ofEpochSecond(session.getExpiresAt());
            return new CheckoutSessionCreated(session.getId(), session.getUrl(), expires);
        } catch (StripeException ex) {
            log.warn("Stripe checkout session creation failed");
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Paiement indisponible");
        }
    }

    @Override
    public void expireSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        requireApiKey();
        try {
            RequestOptions options = RequestOptions.builder().setApiKey(apiKey).build();
            Session.retrieve(sessionId, options).expire(options);
        } catch (StripeException ex) {
            log.warn("Stripe checkout session expire failed");
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Paiement indisponible");
        }
    }

    @Override
    public void refundPaymentIntent(String paymentIntentId, String idempotencyKey) {
        if (paymentIntentId == null || paymentIntentId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Paiement indisponible");
        }
        requireApiKey();
        try {
            RefundCreateParams params = RefundCreateParams.builder()
                    .setPaymentIntent(paymentIntentId)
                    .setReason(RefundCreateParams.Reason.REQUESTED_BY_CUSTOMER)
                    .build();
            RequestOptions options = RequestOptions.builder()
                    .setApiKey(apiKey)
                    .setIdempotencyKey(idempotencyKey)
                    .build();
            Refund.create(params, options);
        } catch (StripeException ex) {
            log.warn("Stripe refund failed");
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Paiement indisponible");
        }
    }

    private void requireApiKey() {
        if (apiKey == null || apiKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Paiement indisponible");
        }
    }

    private static SessionCreateParams.Mode modeOf(String mode) {
        if ("subscription".equalsIgnoreCase(mode)) {
            return SessionCreateParams.Mode.SUBSCRIPTION;
        }
        return SessionCreateParams.Mode.PAYMENT;
    }

    private static SessionCreateParams.LineItem lineItem(CheckoutSessionCreate command) {
        SessionCreateParams.LineItem.PriceData.ProductData product =
                SessionCreateParams.LineItem.PriceData.ProductData.builder()
                        .setName(command.productName())
                        .build();
        SessionCreateParams.LineItem.PriceData price = SessionCreateParams.LineItem.PriceData.builder()
                .setCurrency(command.currency().toLowerCase())
                .setUnitAmount(command.amountCents())
                .setProductData(product)
                .build();
        return SessionCreateParams.LineItem.builder()
                .setQuantity(1L)
                .setPriceData(price)
                .build();
    }

    private static void putMetadata(SessionCreateParams.Builder builder, Map<String, String> metadata) {
        if (metadata == null) {
            return;
        }
        metadata.forEach(builder::putMetadata);
        SessionCreateParams.PaymentIntentData.Builder intent =
                SessionCreateParams.PaymentIntentData.builder();
        metadata.forEach(intent::putMetadata);
        builder.setPaymentIntentData(intent.build());
    }
}
