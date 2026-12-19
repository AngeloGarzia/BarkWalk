package com.barkwalk.user.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.barkwalk.auth.jwt.JwtService;
import com.barkwalk.common.Role;
import com.barkwalk.support.PostgresTestcontainers;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class PersonalDataExportIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = PostgresTestcontainers.create();

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        PostgresTestcontainers.register(registry, POSTGRES);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JwtService jwtService;

    private long userA;
    private long userB;
    private String emailA;
    private String emailB;
    private String messageA;
    private String messageB;
    private String dogA;
    private String dogB;
    private String refreshHash;
    private String passwordMarker;

    @BeforeEach
    void seedTwoAccounts() {
        emailA = "export-a-" + UUID.randomUUID() + "@example.com";
        emailB = "export-b-" + UUID.randomUUID() + "@example.com";
        passwordMarker = "hash-secret-" + UUID.randomUUID();
        refreshHash = "refresh-secret-" + UUID.randomUUID();
        messageA = "message-a-" + UUID.randomUUID();
        messageB = "message-b-" + UUID.randomUUID();
        dogA = "ChienA" + UUID.randomUUID().toString().substring(0, 8);
        dogB = "ChienB" + UUID.randomUUID().toString().substring(0, 8);

        long cityId = jdbc.queryForObject("SELECT id FROM cities WHERE postal_code = '69001' LIMIT 1", Long.class);
        userA = insertUser(emailA, passwordMarker);
        userB = insertUser(emailB, "hash-b");
        jdbc.update(
                "INSERT INTO profiles (user_id, first_name, last_name, city_id, pseudo) VALUES (?, 'Camille', 'Martin', ?, ?)",
                userA,
                cityId,
                "camA" + userA);
        jdbc.update(
                "INSERT INTO profiles (user_id, first_name, last_name, city_id, pseudo) VALUES (?, 'Lea', 'Bernard', ?, ?)",
                userB,
                cityId,
                "leaB" + userB);
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, 'USER'), (?, 'USER')", userA, userB);
        jdbc.update(
                "INSERT INTO refresh_tokens (user_id, token_hash, expires_at) VALUES (?, ?, NOW() + INTERVAL '7 days')",
                userA,
                refreshHash);

        long dogIdA = insertDog(userA, dogA);
        long dogIdB = insertDog(userB, dogB);
        jdbc.update(
                "INSERT INTO dog_documents (dog_id, doc_type, storage_key, expires_at, status) VALUES (?, 'VACCINATION', ?, CURRENT_DATE + 30, 'VALIDATED')",
                dogIdA,
                "dogs/" + dogIdA + "/doc-a.pdf");
        jdbc.update(
                "INSERT INTO walker_profiles (user_id, walker_type, status, siret, stripe_connect_account, bio) VALUES (?, 'INDEP', 'VALIDATED', '12345678900012', 'acct_should_not_export', 'Bio A')",
                userA);

        long meetingPointId = jdbc.queryForObject(
                """
                INSERT INTO meeting_points (city_id, name, address, lat, lng)
                VALUES (?, ?, '3 rue test', 45.78, 4.85) RETURNING id
                """,
                Long.class,
                cityId,
                "Parc export " + UUID.randomUUID());
        long walkId = jdbc.queryForObject(
                """
                INSERT INTO walks (
                    city_id, meeting_point_id, walk_type, title, starts_at, duration_minutes,
                    capacity, price_cents, organizer_user_id, status, accepted_sizes, accepted_energy)
                VALUES (?, ?, 'COMMUNITY', ?, ?, 60, 6, 0, ?, 'COMPLETED',
                        ARRAY['LARGE']::text[], ARRAY['MEDIUM']::text[])
                RETURNING id
                """,
                Long.class,
                cityId,
                meetingPointId,
                "Walk " + UUID.randomUUID(),
                Timestamp.from(Instant.now().minus(2, ChronoUnit.DAYS)),
                userB);
        long bookingA = jdbc.queryForObject(
                "INSERT INTO bookings (walk_id, user_id, dog_id, status, price_cents) VALUES (?, ?, ?, 'COMPLETED', 0) RETURNING id",
                Long.class,
                walkId,
                userA,
                dogIdA);
        jdbc.queryForObject(
                "INSERT INTO bookings (walk_id, user_id, dog_id, status, price_cents) VALUES (?, ?, ?, 'COMPLETED', 0) RETURNING id",
                Long.class,
                walkId,
                userB,
                dogIdB);
        jdbc.update(
                "INSERT INTO attendance (booking_id, departure_status, return_status) VALUES (?, 'PRESENT', 'PRESENT')",
                bookingA);
        jdbc.update(
                "INSERT INTO waitlist_entries (walk_id, user_id, dog_id, position, status) VALUES (?, ?, ?, 1, 'WAITING')",
                walkId,
                userA,
                dogIdA);

        long conversationId = jdbc.queryForObject(
                "INSERT INTO conversations (conversation_type) VALUES ('DIRECT') RETURNING id", Long.class);
        jdbc.update(
                "INSERT INTO conversation_members (conversation_id, user_id) VALUES (?, ?), (?, ?)",
                conversationId,
                userA,
                conversationId,
                userB);
        jdbc.update(
                "INSERT INTO messages (conversation_id, sender_id, body) VALUES (?, ?, ?)",
                conversationId,
                userA,
                messageA);
        jdbc.update(
                "INSERT INTO messages (conversation_id, sender_id, body) VALUES (?, ?, ?)",
                conversationId,
                userB,
                messageB);
        jdbc.update(
                "INSERT INTO reviews (walk_id, author_id, target_user_id, rating, comment) VALUES (?, ?, ?, 5, 'Avis de A')",
                walkId,
                userA,
                userB);
        jdbc.update(
                "INSERT INTO reviews (walk_id, author_id, target_user_id, rating, comment) VALUES (?, ?, ?, 4, 'Avis de B')",
                walkId,
                userB,
                userA);
        jdbc.update(
                "INSERT INTO walk_ratings (walk_id, user_id, rating, comment) VALUES (?, ?, 5, 'Note de A')",
                walkId,
                userA);
        jdbc.update(
                "INSERT INTO reports (reporter_id, target_type, target_id, reason, status) VALUES (?, 'WALK', ?, 'Signalement A', 'OPEN')",
                userA,
                walkId);
        jdbc.update(
                "INSERT INTO reports (reporter_id, target_type, target_id, reason, status) VALUES (?, 'WALK', ?, 'Signalement B', 'OPEN')",
                userB,
                walkId);
        jdbc.update(
                """
                INSERT INTO walk_photos (walk_id, uploaded_by, storage_key, content_type, kind, sort_order, caption)
                VALUES (?, ?, ?, 'image/jpeg', 'GALLERY', 0, 'Photo A')
                """,
                walkId,
                userA,
                "walks/" + walkId + "/photo-a.jpg");
        jdbc.update(
                """
                INSERT INTO walk_photos (walk_id, uploaded_by, storage_key, content_type, kind, sort_order, caption)
                VALUES (?, ?, ?, 'image/jpeg', 'GALLERY', 1, 'Photo B')
                """,
                walkId,
                userB,
                "walks/" + walkId + "/photo-b.jpg");
        jdbc.update("UPDATE users SET terms_accepted_at = NOW(), terms_version = '2026-12' WHERE id = ?", userA);
    }

    @Test
    void exportContainsOnlyOwnDataAndNoSecrets() throws Exception {
        String token = jwtService.createAccessToken(userA, emailA, Set.of(Role.USER));
        MvcResult result = mockMvc.perform(get("/api/me/export").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=barkwalk-mes-donnees.json"))
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).contains(emailA);
        assertThat(body).contains(dogA);
        assertThat(body).contains(messageA);
        assertThat(body).contains("leaB" + userB);
        assertThat(body).contains("2026-12");
        assertThat(body).contains("Avis de A");
        assertThat(body).contains("Note de A");
        assertThat(body).contains("Signalement A");
        assertThat(body).contains("Photo A");
        assertThat(body).contains("VACCINATION");

        assertThat(body).doesNotContain(emailB);
        assertThat(body).doesNotContain(dogB);
        assertThat(body).doesNotContain(messageB);
        assertThat(body).doesNotContain("Avis de B");
        assertThat(body).doesNotContain("Signalement B");
        assertThat(body).doesNotContain("Photo B");
        assertThat(body).doesNotContain(passwordMarker);
        assertThat(body).doesNotContain("passwordHash");
        assertThat(body).doesNotContain("password_hash");
        assertThat(body).doesNotContain(refreshHash);
        assertThat(body).doesNotContain("refreshToken");
        assertThat(body).doesNotContain("acct_should_not_export");
        assertThat(body).doesNotContain("stripeConnect");
    }

    @Test
    void exportRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/me/export")).andExpect(status().isUnauthorized());
    }

    private long insertUser(String userEmail, String passwordHash) {
        return jdbc.queryForObject(
                """
                INSERT INTO users (email, password_hash, email_verified, enabled, deleted)
                VALUES (?, ?, TRUE, TRUE, FALSE) RETURNING id
                """,
                Long.class,
                userEmail,
                passwordHash);
    }

    private long insertDog(long ownerId, String name) {
        return jdbc.queryForObject(
                """
                INSERT INTO dogs (
                    owner_id, name, breed, sex, size_category, energy_level,
                    sociability_dogs, sociability_humans, dossier_status)
                VALUES (?, ?, 'Labrador', 'FEMALE', 'LARGE', 'MEDIUM', 'GOOD', 'GOOD', 'VALIDATED')
                RETURNING id
                """,
                Long.class,
                ownerId,
                name);
    }
}
