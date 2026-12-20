package com.barkwalk.payment.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.barkwalk.auth.jwt.JwtService;
import com.barkwalk.common.Role;
import com.barkwalk.payment.stripe.CheckoutSessionCreate;
import com.barkwalk.payment.stripe.CheckoutSessionCreated;
import com.barkwalk.payment.stripe.StripeGateway;
import com.barkwalk.support.PostgresTestcontainers;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Set;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// Réservation → checkout (gateway factice) → webhook signé → confirmation unique.
@SpringBootTest
@AutoConfigureMockMvc
@Import(PaymentCheckoutFlowIT.FakeStripeConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class PaymentCheckoutFlowIT {

    private static final String SECRET = "whsec_checkout_secret";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = PostgresTestcontainers.create();

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        PostgresTestcontainers.register(registry, POSTGRES);
        registry.add("barkwalk.stripe.webhook-secret", () -> SECRET);
        registry.add("stripe.webhook-secret", () -> SECRET);
        registry.add("barkwalk.app.public-url", () -> "http://localhost:4200");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private FakeStripeGateway stripeGateway;

    private long bookingId;
    private long userId;
    private String email;

    @BeforeEach
    void seed() {
        stripeGateway.lastCreate.set(null);
        long cityId = jdbc.queryForObject("SELECT id FROM cities WHERE postal_code = '69001' LIMIT 1", Long.class);
        email = "checkout-" + UUID.randomUUID() + "@example.com";
        userId = insertUser(email);
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, 'USER')", userId);
        jdbc.update(
                "INSERT INTO profiles (user_id, first_name, last_name, city_id) VALUES (?, 'Pat', 'Compte', ?)",
                userId,
                cityId);
        long walkerUserId = insertUser("walker-" + UUID.randomUUID() + "@example.com");
        jdbc.update(
                "INSERT INTO profiles (user_id, first_name, last_name, city_id) VALUES (?, 'Sam', 'Walker', ?)",
                walkerUserId,
                cityId);
        long walkerProfileId = jdbc.queryForObject(
                """
                INSERT INTO walker_profiles (user_id, walker_type, status)
                VALUES (?, 'STAFF', 'VALIDATED') RETURNING id
                """,
                Long.class,
                walkerUserId);
        long meetingPointId = jdbc.queryForObject(
                """
                INSERT INTO meeting_points (city_id, name, address, lat, lng)
                VALUES (?, ?, '1 rue test', 45.78, 4.85) RETURNING id
                """,
                Long.class,
                cityId,
                "Parc checkout " + UUID.randomUUID());
        long dogId = jdbc.queryForObject(
                """
                INSERT INTO dogs (
                    owner_id, name, breed, sex, size_category, energy_level,
                    sociability_dogs, sociability_humans, dossier_status)
                VALUES (?, 'Rex', 'Berger', 'MALE', 'LARGE', 'HIGH', 'GOOD', 'GOOD', 'VALIDATED')
                RETURNING id
                """,
                Long.class,
                userId);
        long walkId = jdbc.queryForObject(
                """
                INSERT INTO walks (
                    city_id, meeting_point_id, walk_type, title, starts_at, duration_minutes,
                    capacity, price_cents, walker_id, status, accepted_sizes, accepted_energy)
                VALUES (?, ?, 'STAFF_GUIDED', ?, ?, 60, 6, 2000, ?, 'PUBLISHED',
                        ARRAY['LARGE']::text[], ARRAY['HIGH']::text[])
                RETURNING id
                """,
                Long.class,
                cityId,
                meetingPointId,
                "Walk " + UUID.randomUUID(),
                Timestamp.from(Instant.now().plus(3, ChronoUnit.DAYS)),
                walkerProfileId);
        bookingId = jdbc.queryForObject(
                """
                INSERT INTO bookings (
                    walk_id, user_id, dog_id, status, price_cents, payment_required, payment_expires_at)
                VALUES (?, ?, ?, 'PENDING_PAYMENT', 2000, TRUE, ?) RETURNING id
                """,
                Long.class,
                walkId,
                userId,
                dogId,
                Timestamp.from(Instant.now().plus(40, ChronoUnit.MINUTES)));
    }

    @Test
    void checkoutThenSignedWebhook_confirmsOnce() throws Exception {
        String token = jwtService.createAccessToken(userId, email, Set.of(Role.USER));
        mockMvc.perform(post("/api/bookings/" + bookingId + "/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value("https://checkout.stripe.test/cs_it_" + bookingId));

        assertThat(stripeGateway.lastCreate.get().amountCents()).isEqualTo(2000);
        assertThat(stripeGateway.lastCreate.get().idempotencyKey()).isEqualTo("booking-" + bookingId + "-1");

        String payload = bookingPayload("evt_checkout_" + bookingId, bookingId);
        String signature = sign(payload, SECRET);
        mockMvc.perform(post("/api/payments/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", signature)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ok"));
        mockMvc.perform(post("/api/payments/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", signature)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("duplicate"));

        String status = jdbc.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, bookingId);
        assertThat(status).isEqualTo("CONFIRMED");
        Integer payments = jdbc.queryForObject(
                "SELECT COUNT(*) FROM payments WHERE booking_id = ?", Integer.class, bookingId);
        assertThat(payments).isEqualTo(1);
    }

    @Test
    void concurrentCheckoutCreatesOneSession() throws Exception {
        stripeGateway.creates.set(0);
        String token = jwtService.createAccessToken(userId, email, Set.of(Role.USER));
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Future<String>> futures = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            futures.add(pool.submit(() -> {
                try {
                    start.await(5, TimeUnit.SECONDS);
                    var result = mockMvc.perform(post("/api/bookings/" + bookingId + "/checkout")
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                            .andReturn();
                    assertThat(result.getResponse().getStatus()).isEqualTo(200);
                    return result.getResponse().getContentAsString();
                } finally {
                    done.countDown();
                }
            }));
        }
        start.countDown();
        assertThat(done.await(20, TimeUnit.SECONDS)).isTrue();
        String first = futures.get(0).get(5, TimeUnit.SECONDS);
        String second = futures.get(1).get(5, TimeUnit.SECONDS);
        pool.shutdownNow();
        assertThat(first).isEqualTo(second);
        assertThat(first).contains("https://checkout.stripe.test/");
        assertThat(stripeGateway.creates.get()).isEqualTo(1);
        Integer sessions = jdbc.queryForObject(
                "SELECT COUNT(*) FROM payment_sessions WHERE booking_id = ?", Integer.class, bookingId);
        assertThat(sessions).isEqualTo(1);
    }

    @Test
    void freeCancelRefundsPaidBooking() throws Exception {
        String token = jwtService.createAccessToken(userId, email, Set.of(Role.USER));
        mockMvc.perform(post("/api/bookings/" + bookingId + "/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());
        String payload = bookingPayload("evt_refund_" + bookingId, bookingId);
        mockMvc.perform(post("/api/payments/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", sign(payload, SECRET))
                        .content(payload))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/bookings/" + bookingId + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());

        String bookingStatus = jdbc.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, bookingId);
        String paymentStatus = jdbc.queryForObject(
                "SELECT status FROM payments WHERE booking_id = ?", String.class, bookingId);
        assertThat(bookingStatus).isEqualTo("CANCELLED_FREE");
        assertThat(paymentStatus).isEqualTo("REFUNDED");
        assertThat(stripeGateway.lastRefund.get()).isEqualTo("pi_checkout");
    }

    private long insertUser(String userEmail) {
        return jdbc.queryForObject(
                """
                INSERT INTO users (email, password_hash, email_verified, enabled, deleted)
                VALUES (?, 'hash', TRUE, TRUE, FALSE) RETURNING id
                """,
                Long.class,
                userEmail);
    }

    private String bookingPayload(String eventId, long id) {
        return "{\"id\":\"" + eventId + "\",\"object\":\"event\",\"type\":\"checkout.session.completed\","
                + "\"data\":{\"object\":{\"id\":\"cs_it_" + id + "\",\"object\":\"checkout.session\","
                + "\"payment_status\":\"paid\",\"payment_intent\":\"pi_checkout\",\"amount_total\":2000,"
                + "\"currency\":\"eur\",\"metadata\":{\"booking_id\":\"" + id + "\"}}}}";
    }

    private static String sign(String payload, String secret) throws Exception {
        long timestamp = Instant.now().getEpochSecond();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] digest = mac.doFinal((timestamp + "." + payload).getBytes(StandardCharsets.UTF_8));
        return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(digest);
    }

    @TestConfiguration
    static class FakeStripeConfig {
        @Bean
        @Primary
        FakeStripeGateway stripeGateway() {
            return new FakeStripeGateway();
        }
    }

    static class FakeStripeGateway implements StripeGateway {
        final AtomicReference<CheckoutSessionCreate> lastCreate = new AtomicReference<>();
        final AtomicInteger creates = new AtomicInteger();

        @Override
        public CheckoutSessionCreated createCheckoutSession(CheckoutSessionCreate command) {
            lastCreate.set(command);
            creates.incrementAndGet();
            String bookingId = command.metadata().get("booking_id");
            String sessionId = "cs_it_" + bookingId;
            return new CheckoutSessionCreated(
                    sessionId, "https://checkout.stripe.test/" + sessionId, command.expiresAt());
        }

        @Override
        public void expireSession(String sessionId) {
            // pas d'appel réseau
        }

        final AtomicReference<String> lastRefund = new AtomicReference<>();

        @Override
        public void refundPaymentIntent(String paymentIntentId, String idempotencyKey) {
            lastRefund.set(paymentIntentId);
        }
    }
}
