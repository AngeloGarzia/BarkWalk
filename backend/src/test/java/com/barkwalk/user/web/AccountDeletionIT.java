package com.barkwalk.user.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.barkwalk.auth.jwt.JwtService;
import com.barkwalk.common.PrivacyService;
import com.barkwalk.common.Role;
import com.barkwalk.support.PostgresTestcontainers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class AccountDeletionIT {

    @TempDir
    static Path uploads;

    @Container
    static final PostgreSQLContainer<?> POSTGRES = PostgresTestcontainers.create();

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        PostgresTestcontainers.register(registry, POSTGRES);
        registry.add("barkwalk.storage.local-path", () -> uploads.toAbsolutePath().toString());
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PrivacyService privacyService;

    private long userId;
    private String email;
    private long dogId;
    private long bookingId;
    private long paymentId;
    private long messageId;
    private long reviewId;
    private long auditId;
    private String profilePhotoKey;
    private String dogPhotoKey;
    private String dogDocKey;
    private String diplomaKey;
    private String walkerDocKey;
    private String galleryPhotoKey;
    private String promoPhotoKey;
    private String walkerPromoPhotoKey;
    private long ownedWalkId;
    private long walkerId;

    @BeforeEach
    void seedAccountGraph() throws Exception {
        email = "erase-" + UUID.randomUUID() + "@example.com";
        long cityId = jdbc.queryForObject("SELECT id FROM cities WHERE postal_code = '69001' LIMIT 1", Long.class);
        userId = insertUser(email);
        jdbc.update(
                """
                INSERT INTO profiles (user_id, first_name, last_name, phone, bio, city_id, pseudo)
                VALUES (?, 'Camille', 'Martin', '+33601020304', 'Bio perso', ?, ?)
                """,
                userId,
                cityId,
                "p" + userId);
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, 'USER'), (?, 'WALKER_INDEP')", userId, userId);

        profilePhotoKey = "profiles/" + userId + "/face-photo.jpg";
        writeUpload(profilePhotoKey);
        jdbc.update(
                """
                INSERT INTO profile_photos (user_id, storage_key, content_type, sort_order)
                VALUES (?, ?, 'image/jpeg', 0)
                """,
                userId,
                profilePhotoKey);

        dogId = jdbc.queryForObject(
                """
                INSERT INTO dogs (
                    owner_id, name, breed, sex, size_category, energy_level,
                    sociability_dogs, sociability_humans, dossier_status, identification_number)
                VALUES (?, 'Nala', 'Labrador', 'FEMALE', 'LARGE', 'MEDIUM', 'GOOD', 'GOOD', 'VALIDATED', '250269123456789')
                RETURNING id
                """,
                Long.class,
                userId);
        dogPhotoKey = "dogs/" + dogId + "/nala-photo.jpg";
        writeUpload(dogPhotoKey);
        jdbc.update(
                """
                INSERT INTO dog_photos (dog_id, storage_key, content_type, sort_order)
                VALUES (?, ?, 'image/jpeg', 0)
                """,
                dogId,
                dogPhotoKey);
        dogDocKey = "dogs/" + dogId + "/vaccination-record.pdf";
        writeUpload(dogDocKey);
        jdbc.update(
                """
                INSERT INTO dog_documents (dog_id, doc_type, storage_key, status)
                VALUES (?, 'VACCINATION', ?, 'VALIDATED')
                """,
                dogId,
                dogDocKey);

        diplomaKey = "walkers/" + userId + "/diploma-scan.pdf";
        String rcProKey = "walkers/" + userId + "/rcpro-scan.pdf";
        writeUpload(diplomaKey);
        writeUpload(rcProKey);
        walkerId = jdbc.queryForObject(
                """
                INSERT INTO walker_profiles (
                    user_id, walker_type, status, siret, diploma_key, rc_pro_key, rc_pro_expires_at, stripe_connect_account, bio)
                VALUES (?, 'INDEP', 'VALIDATED', '12345678900012', ?, ?, CURRENT_DATE + 30, 'acct_test_connect', 'Bio encadrant')
                RETURNING id
                """,
                Long.class,
                userId,
                diplomaKey,
                rcProKey);
        walkerDocKey = "walkers/" + userId + "/siret-proof.pdf";
        writeUpload(walkerDocKey);
        jdbc.update(
                """
                INSERT INTO walker_documents (walker_id, doc_type, storage_key, status)
                VALUES (?, 'SIRET', ?, 'VALIDATED')
                """,
                walkerId,
                walkerDocKey);

        long otherUserId = insertUser("peer-" + UUID.randomUUID() + "@example.com");
        jdbc.update(
                "INSERT INTO profiles (user_id, first_name, last_name, city_id) VALUES (?, 'Pair', 'Aidant', ?)",
                otherUserId,
                cityId);

        long walkerStaffUser = insertUser("staff-" + UUID.randomUUID() + "@example.com");
        jdbc.update(
                "INSERT INTO profiles (user_id, first_name, last_name, city_id) VALUES (?, 'Sam', 'Staff', ?)",
                walkerStaffUser,
                cityId);
        long staffWalkerId = jdbc.queryForObject(
                """
                INSERT INTO walker_profiles (user_id, walker_type, status)
                VALUES (?, 'STAFF', 'VALIDATED') RETURNING id
                """,
                Long.class,
                walkerStaffUser);
        long meetingPointId = jdbc.queryForObject(
                """
                INSERT INTO meeting_points (city_id, name, address, lat, lng)
                VALUES (?, ?, '2 rue test', 45.78, 4.85) RETURNING id
                """,
                Long.class,
                cityId,
                "Parc rgpd " + UUID.randomUUID());
        long walkId = jdbc.queryForObject(
                """
                INSERT INTO walks (
                    city_id, meeting_point_id, walk_type, title, starts_at, duration_minutes,
                    capacity, price_cents, walker_id, status, accepted_sizes, accepted_energy)
                VALUES (?, ?, 'STAFF_GUIDED', ?, ?, 60, 6, 1500, ?, 'COMPLETED',
                        ARRAY['LARGE']::text[], ARRAY['MEDIUM']::text[])
                RETURNING id
                """,
                Long.class,
                cityId,
                meetingPointId,
                "Walk " + UUID.randomUUID(),
                Timestamp.from(Instant.now().minus(3, ChronoUnit.DAYS)),
                staffWalkerId);
        bookingId = jdbc.queryForObject(
                """
                INSERT INTO bookings (walk_id, user_id, dog_id, status, price_cents)
                VALUES (?, ?, ?, 'COMPLETED', 1500) RETURNING id
                """,
                Long.class,
                walkId,
                userId,
                dogId);
        paymentId = jdbc.queryForObject(
                """
                INSERT INTO payments (user_id, booking_id, amount_cents, payment_type, status, stripe_payment_intent)
                VALUES (?, ?, 1500, 'BOOKING', 'SUCCEEDED', 'pi_keep_accounting') RETURNING id
                """,
                Long.class,
                userId,
                bookingId);

        long conversationId = jdbc.queryForObject(
                "INSERT INTO conversations (conversation_type) VALUES ('DIRECT') RETURNING id", Long.class);
        jdbc.update(
                "INSERT INTO conversation_members (conversation_id, user_id) VALUES (?, ?), (?, ?)",
                conversationId,
                userId,
                conversationId,
                otherUserId);
        messageId = jdbc.queryForObject(
                """
                INSERT INTO messages (conversation_id, sender_id, body)
                VALUES (?, ?, 'Bonjour, on se retrouve au parc') RETURNING id
                """,
                Long.class,
                conversationId,
                userId);
        reviewId = jdbc.queryForObject(
                """
                INSERT INTO reviews (walk_id, author_id, target_user_id, rating, comment)
                VALUES (?, ?, ?, 5, 'Tres bonne balade') RETURNING id
                """,
                Long.class,
                walkId,
                userId,
                walkerStaffUser);
        auditId = jdbc.queryForObject(
                """
                INSERT INTO audit_log (actor_id, action, entity_type, entity_id, details)
                VALUES (?, 'ACCOUNT_VIEW', 'user', ?, 'trace') RETURNING id
                """,
                Long.class,
                userId,
                userId);

        ownedWalkId = jdbc.queryForObject(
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
                "Owned " + UUID.randomUUID(),
                Timestamp.from(Instant.now().minus(4, ChronoUnit.DAYS)),
                userId);
        galleryPhotoKey = "walks/" + walkId + "/gallery-owner.jpg";
        promoPhotoKey = "walks/" + ownedWalkId + "/promo-owner.jpg";
        writeUpload(galleryPhotoKey);
        writeUpload(promoPhotoKey);
        jdbc.update(
                """
                INSERT INTO walk_photos (walk_id, uploaded_by, storage_key, content_type, kind, sort_order)
                VALUES (?, ?, ?, 'image/jpeg', 'GALLERY', 0)
                """,
                walkId,
                userId,
                galleryPhotoKey);
        jdbc.update(
                """
                INSERT INTO walk_photos (walk_id, uploaded_by, storage_key, content_type, kind, sort_order)
                VALUES (?, ?, ?, 'image/jpeg', 'PROMO', 0)
                """,
                ownedWalkId,
                userId,
                promoPhotoKey);

        long walkerWalkId = jdbc.queryForObject(
                """
                INSERT INTO walks (
                    city_id, meeting_point_id, walk_type, title, starts_at, duration_minutes,
                    capacity, price_cents, walker_id, status, accepted_sizes, accepted_energy)
                VALUES (?, ?, 'INDEP_GUIDED', ?, ?, 60, 6, 1500, ?, 'COMPLETED',
                        ARRAY['LARGE']::text[], ARRAY['MEDIUM']::text[])
                RETURNING id
                """,
                Long.class,
                cityId,
                meetingPointId,
                "Walker " + UUID.randomUUID(),
                Timestamp.from(Instant.now().minus(5, ChronoUnit.DAYS)),
                walkerId);
        walkerPromoPhotoKey = "walks/" + walkerWalkId + "/promo-walker.jpg";
        writeUpload(walkerPromoPhotoKey);
        jdbc.update(
                """
                INSERT INTO walk_photos (walk_id, uploaded_by, storage_key, content_type, kind, sort_order)
                VALUES (?, ?, ?, 'image/jpeg', 'PROMO', 0)
                """,
                walkerWalkId,
                userId,
                walkerPromoPhotoKey);
    }

    @Test
    void deleteAccount_removesIdentifyingDataAndKeepsLedger() throws Exception {
        String token = jwtService.createAccessToken(userId, email, Set.of(Role.USER, Role.WALKER_INDEP));
        mockMvc.perform(delete("/api/me/account").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNoContent());

        String storedEmail = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, userId);
        assertThat(storedEmail).startsWith("deleted+").endsWith("@anonymized.invalid");
        assertThat(jdbc.queryForObject("SELECT first_name FROM profiles WHERE user_id = ?", String.class, userId))
                .isEqualTo("Membre");
        assertThat(jdbc.queryForObject("SELECT last_name FROM profiles WHERE user_id = ?", String.class, userId))
                .isEqualTo("supprimé");
        assertThat(jdbc.queryForObject("SELECT phone FROM profiles WHERE user_id = ?", String.class, userId)).isNull();
        assertThat(jdbc.queryForObject("SELECT bio FROM profiles WHERE user_id = ?", String.class, userId)).isNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dogs WHERE owner_id = ?", Integer.class, userId)).isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM dog_documents WHERE storage_key = ?", Integer.class, dogDocKey))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT siret FROM walker_profiles WHERE user_id = ?", String.class, userId))
                .isNull();
        assertThat(jdbc.queryForObject("SELECT bio FROM walker_profiles WHERE user_id = ?", String.class, userId))
                .isNull();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM walk_photos WHERE storage_key IN (?, ?, ?)",
                        Integer.class,
                        galleryPhotoKey,
                        promoPhotoKey,
                        walkerPromoPhotoKey))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT diploma_key FROM walker_profiles WHERE user_id = ?", String.class, userId))
                .isNull();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM walker_documents WHERE storage_key = ?", Integer.class, walkerDocKey))
                .isZero();

        assertThat(jdbc.queryForObject("SELECT body FROM messages WHERE id = ?", String.class, messageId))
                .isEqualTo("Bonjour, on se retrouve au parc");
        assertThat(jdbc.queryForObject("SELECT sender_id FROM messages WHERE id = ?", Long.class, messageId))
                .isEqualTo(userId);
        assertThat(privacyService.displayName(userId)).isEqualTo("Membre supprimé");
        assertThat(jdbc.queryForObject("SELECT comment FROM reviews WHERE id = ?", String.class, reviewId))
                .isEqualTo("Tres bonne balade");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM bookings WHERE id = ?", Integer.class, bookingId))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT dog_id FROM bookings WHERE id = ?", Long.class, bookingId)).isNull();

        assertThat(jdbc.queryForObject("SELECT amount_cents FROM payments WHERE id = ?", Integer.class, paymentId))
                .isEqualTo(1500);
        assertThat(jdbc.queryForObject(
                        "SELECT stripe_payment_intent FROM payments WHERE id = ?", String.class, paymentId))
                .isEqualTo("pi_keep_accounting");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE id = ?", Integer.class, auditId))
                .isEqualTo(1);

        assertThat(Files.exists(uploads.resolve(profilePhotoKey))).isFalse();
        assertThat(Files.exists(uploads.resolve(dogPhotoKey))).isFalse();
        assertThat(Files.exists(uploads.resolve(dogDocKey))).isFalse();
        assertThat(Files.exists(uploads.resolve(diplomaKey))).isFalse();
        assertThat(Files.exists(uploads.resolve(walkerDocKey))).isFalse();
        assertThat(Files.exists(uploads.resolve(galleryPhotoKey))).isFalse();
        assertThat(Files.exists(uploads.resolve(promoPhotoKey))).isFalse();
        assertThat(Files.exists(uploads.resolve(walkerPromoPhotoKey))).isFalse();
    }

    @Test
    void deleteAccount_refusesUpcomingPublishedWalk() throws Exception {
        long cityId = jdbc.queryForObject("SELECT id FROM cities WHERE postal_code = '69001' LIMIT 1", Long.class);
        long meetingPointId = jdbc.queryForObject(
                "SELECT id FROM meeting_points WHERE city_id = ? ORDER BY id DESC LIMIT 1", Long.class, cityId);
        jdbc.update(
                """
                INSERT INTO walks (
                    city_id, meeting_point_id, walk_type, title, starts_at, duration_minutes,
                    capacity, price_cents, organizer_user_id, status, accepted_sizes, accepted_energy)
                VALUES (?, ?, 'COMMUNITY', ?, ?, 60, 6, 0, ?, 'PUBLISHED',
                        ARRAY['LARGE']::text[], ARRAY['MEDIUM']::text[])
                """,
                cityId,
                meetingPointId,
                "Upcoming " + UUID.randomUUID(),
                Timestamp.from(Instant.now().plus(3, ChronoUnit.DAYS)),
                userId);

        String token = jwtService.createAccessToken(userId, email, Set.of(Role.USER, Role.WALKER_INDEP));
        mockMvc.perform(delete("/api/me/account").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT deleted FROM users WHERE id = ?", Boolean.class, userId)).isFalse();
    }

    @Test
    void deleteAccount_refusesInProgressWalkAsOrganizer() throws Exception {
        long cityId = jdbc.queryForObject("SELECT id FROM cities WHERE postal_code = '69001' LIMIT 1", Long.class);
        long meetingPointId = jdbc.queryForObject(
                "SELECT id FROM meeting_points WHERE city_id = ? ORDER BY id DESC LIMIT 1", Long.class, cityId);
        jdbc.update(
                """
                INSERT INTO walks (
                    city_id, meeting_point_id, walk_type, title, starts_at, duration_minutes,
                    capacity, price_cents, organizer_user_id, status, accepted_sizes, accepted_energy)
                VALUES (?, ?, 'COMMUNITY', ?, ?, 60, 6, 0, ?, 'IN_PROGRESS',
                        ARRAY['LARGE']::text[], ARRAY['MEDIUM']::text[])
                """,
                cityId,
                meetingPointId,
                "Live " + UUID.randomUUID(),
                Timestamp.from(Instant.now().minus(10, ChronoUnit.MINUTES)),
                userId);

        String token = jwtService.createAccessToken(userId, email, Set.of(Role.USER, Role.WALKER_INDEP));
        mockMvc.perform(delete("/api/me/account").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT deleted FROM users WHERE id = ?", Boolean.class, userId)).isFalse();
    }

    @Test
    void deleteAccount_refusesInProgressWalkAsWalker() throws Exception {
        long cityId = jdbc.queryForObject("SELECT id FROM cities WHERE postal_code = '69001' LIMIT 1", Long.class);
        long meetingPointId = jdbc.queryForObject(
                "SELECT id FROM meeting_points WHERE city_id = ? ORDER BY id DESC LIMIT 1", Long.class, cityId);
        jdbc.update(
                """
                INSERT INTO walks (
                    city_id, meeting_point_id, walk_type, title, starts_at, duration_minutes,
                    capacity, price_cents, walker_id, status, accepted_sizes, accepted_energy)
                VALUES (?, ?, 'INDEP_GUIDED', ?, ?, 60, 6, 1500, ?, 'IN_PROGRESS',
                        ARRAY['LARGE']::text[], ARRAY['MEDIUM']::text[])
                """,
                cityId,
                meetingPointId,
                "Live walker " + UUID.randomUUID(),
                Timestamp.from(Instant.now().minus(10, ChronoUnit.MINUTES)),
                walkerId);

        String token = jwtService.createAccessToken(userId, email, Set.of(Role.USER, Role.WALKER_INDEP));
        mockMvc.perform(delete("/api/me/account").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT deleted FROM users WHERE id = ?", Boolean.class, userId)).isFalse();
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

    private static void writeUpload(String key) throws Exception {
        Path target = uploads.resolve(key);
        Files.createDirectories(target.getParent());
        Files.writeString(target, "fixture-" + key);
    }
}
