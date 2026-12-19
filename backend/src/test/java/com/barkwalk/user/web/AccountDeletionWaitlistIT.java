package com.barkwalk.user.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.barkwalk.auth.jwt.JwtService;
import com.barkwalk.common.Role;
import com.barkwalk.support.PostgresTestcontainers;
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
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class AccountDeletionWaitlistIT {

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

    private long offeredUserId;
    private String offeredEmail;
    private long waitingUserId;
    private long offeredEntryId;
    private long waitingEntryId;
    private long waitingOnlyEntryId;

    @BeforeEach
    void seedWaitlist() {
        long cityId = jdbc.queryForObject("SELECT id FROM cities WHERE postal_code = '69001' LIMIT 1", Long.class);
        offeredEmail = "offered-" + UUID.randomUUID() + "@example.com";
        offeredUserId = insertPerson(offeredEmail, cityId, "Lea");
        waitingUserId = insertPerson("waiting-" + UUID.randomUUID() + "@example.com", cityId, "Noe");
        long waitingOnlyUserId = insertPerson("solo-" + UUID.randomUUID() + "@example.com", cityId, "Mia");
        long offeredDog = insertDog(offeredUserId, "Pixel");
        long waitingDog = insertDog(waitingUserId, "Nala");
        long waitingOnlyDog = insertDog(waitingOnlyUserId, "Rex");

        long walkerUserId = insertPerson("walker-" + UUID.randomUUID() + "@example.com", cityId, "Sam");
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
                VALUES (?, ?, '4 rue test', 45.78, 4.85) RETURNING id
                """,
                Long.class,
                cityId,
                "Parc file " + UUID.randomUUID());
        long walkId = jdbc.queryForObject(
                """
                INSERT INTO walks (
                    city_id, meeting_point_id, walk_type, title, starts_at, duration_minutes,
                    capacity, price_cents, walker_id, status, accepted_sizes, accepted_energy)
                VALUES (?, ?, 'STAFF_GUIDED', ?, ?, 60, 2, 0, ?, 'PUBLISHED',
                        ARRAY['MEDIUM']::text[], ARRAY['MEDIUM']::text[])
                RETURNING id
                """,
                Long.class,
                cityId,
                meetingPointId,
                "Walk " + UUID.randomUUID(),
                Timestamp.from(Instant.now().plus(4, ChronoUnit.DAYS)),
                walkerProfileId);
        offeredEntryId = jdbc.queryForObject(
                """
                INSERT INTO waitlist_entries (walk_id, user_id, dog_id, position, status, offered_at, offer_expires_at)
                VALUES (?, ?, ?, 1, 'OFFERED', NOW(), NOW() + INTERVAL '2 hours') RETURNING id
                """,
                Long.class,
                walkId,
                offeredUserId,
                offeredDog);
        waitingEntryId = jdbc.queryForObject(
                """
                INSERT INTO waitlist_entries (walk_id, user_id, dog_id, position, status)
                VALUES (?, ?, ?, 2, 'WAITING') RETURNING id
                """,
                Long.class,
                walkId,
                waitingUserId,
                waitingDog);

        long otherWalkId = jdbc.queryForObject(
                """
                INSERT INTO walks (
                    city_id, meeting_point_id, walk_type, title, starts_at, duration_minutes,
                    capacity, price_cents, walker_id, status, accepted_sizes, accepted_energy)
                VALUES (?, ?, 'STAFF_GUIDED', ?, ?, 60, 2, 0, ?, 'PUBLISHED',
                        ARRAY['MEDIUM']::text[], ARRAY['MEDIUM']::text[])
                RETURNING id
                """,
                Long.class,
                cityId,
                meetingPointId,
                "Walk solo " + UUID.randomUUID(),
                Timestamp.from(Instant.now().plus(5, ChronoUnit.DAYS)),
                walkerProfileId);
        waitingOnlyEntryId = jdbc.queryForObject(
                """
                INSERT INTO waitlist_entries (walk_id, user_id, dog_id, position, status)
                VALUES (?, ?, ?, 1, 'WAITING') RETURNING id
                """,
                Long.class,
                otherWalkId,
                waitingOnlyUserId,
                waitingOnlyDog);
        this.waitingOnlyUserId = waitingOnlyUserId;
    }

    private long waitingOnlyUserId;

    @Test
    void deleteAccount_cancelsWaitlistAndOffersSeatToNext() throws Exception {
        String token = jwtService.createAccessToken(offeredUserId, offeredEmail, Set.of(Role.USER));
        mockMvc.perform(delete("/api/me/account").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT status FROM waitlist_entries WHERE id = ?", String.class, offeredEntryId))
                .isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT status FROM waitlist_entries WHERE id = ?", String.class, waitingEntryId))
                .isEqualTo("OFFERED");
    }

    @Test
    void deleteAccount_cancelsWaitingEntryWithoutOffer() throws Exception {
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, waitingOnlyUserId);
        String token = jwtService.createAccessToken(waitingOnlyUserId, email, Set.of(Role.USER));
        mockMvc.perform(delete("/api/me/account").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject(
                        "SELECT status FROM waitlist_entries WHERE id = ?", String.class, waitingOnlyEntryId))
                .isEqualTo("CANCELLED");
    }

    private long insertPerson(String email, long cityId, String firstName) {
        long userId = jdbc.queryForObject(
                """
                INSERT INTO users (email, password_hash, email_verified, enabled, deleted)
                VALUES (?, 'hash', TRUE, TRUE, FALSE) RETURNING id
                """,
                Long.class,
                email);
        jdbc.update(
                "INSERT INTO profiles (user_id, first_name, last_name, city_id) VALUES (?, ?, 'Test', ?)",
                userId,
                firstName,
                cityId);
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, 'USER')", userId);
        return userId;
    }

    private long insertDog(long ownerId, String name) {
        return jdbc.queryForObject(
                """
                INSERT INTO dogs (
                    owner_id, name, breed, sex, size_category, energy_level,
                    sociability_dogs, sociability_humans, dossier_status)
                VALUES (?, ?, 'Beagle', 'FEMALE', 'MEDIUM', 'MEDIUM', 'GOOD', 'GOOD', 'VALIDATED')
                RETURNING id
                """,
                Long.class,
                ownerId,
                name);
    }
}
