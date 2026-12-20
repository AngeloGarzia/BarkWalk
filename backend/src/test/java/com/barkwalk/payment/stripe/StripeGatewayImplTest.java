package com.barkwalk.payment.stripe;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class StripeGatewayImplTest {

    @Test
    void createCheckoutSession_rejectsMissingApiKey() {
        StripeGatewayImpl gateway = new StripeGatewayImpl("");
        CheckoutSessionCreate command = new CheckoutSessionCreate(
                "booking-1-1",
                "payment",
                "eur",
                2000,
                "Balade",
                "http://localhost:4200/paiement/succes?booking=1",
                "http://localhost:4200/paiement/annule?booking=1",
                "booking-1",
                Map.of("booking_id", "1"),
                Instant.now().plusSeconds(1800),
                "fr");

        assertThatThrownBy(() -> gateway.createCheckoutSession(command))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    org.assertj.core.api.Assertions.assertThat(rse.getStatusCode())
                            .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    org.assertj.core.api.Assertions.assertThat(rse.getReason()).isEqualTo("Paiement indisponible");
                });
    }

    @Test
    void expireSession_rejectsMissingApiKey() {
        StripeGatewayImpl gateway = new StripeGatewayImpl("  ");
        assertThatThrownBy(() -> gateway.expireSession("cs_test"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void refundPaymentIntent_rejectsMissingApiKey() {
        StripeGatewayImpl gateway = new StripeGatewayImpl("");
        assertThatThrownBy(() -> gateway.refundPaymentIntent("pi_test", "refund-booking-1"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }
}
