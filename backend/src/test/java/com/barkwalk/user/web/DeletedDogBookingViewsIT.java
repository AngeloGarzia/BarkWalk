package com.barkwalk.user.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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
class DeletedDogBookingViewsIT {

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

    private long ownerId;
    private String ownerEmail;
    private long adminId;
    private String adminEmail;
    private long walkId;
    private long bookingId;

    @BeforeEach
    void seedCompletedWalkWithBooking() {
        long cityId = jdbc.queryForObject("SELECT id FROM cities WHERE postal_code = '69001' LIMIT 1", Long.class);
        ownerEmail = "owner-" + UUID.randomUUID() + "@example.com";
        ownerId = insertUser(ownerEmail);
        jdbc.update(
                "INSERT INTO profiles (user_id, first_name, last_name, city_id) VALUES (?, 'Lea', 'Promeneuse', ?)",
                ownerId,
                cityId);
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, 'USER')", ownerId);
        long dogId = jdbc.queryForObject(
                """
                INSERT INTO dogs (
                    owner_id, name, breed, sex, size_category, energy_level,
                    sociability_dogs, sociability_humans, dossier_status)
                VALUES (?, 'Pixel', 'Beagle', 'MALE', 'MEDIUM', 'MEDIUM', 'GOOD', 'GOOD', 'VALIDATED')
                RETURNING id
                """,
                Long.class,
                ownerId);

        long walkerUserId = insertUser("walker-" + UUID.randomUUID() + "@example.com");
        jdbc.update(
                "INSERT INTO profiles (user_id, first_name, last_name, city_id) VALUES (?, 'Sam', 'Staff', ?)",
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
                VALUES (?, ?, '3 rue test', 45.78, 4.85) RETURNING id
                """,
                Long.class,
                cityId,
                "Parc chien " + UUID.randomUUID());
        walkId = jdbc.queryForObject(
                """
                INSERT INTO walks (
                    city_id, meeting_point_id, walk_type, title, starts_at, duration_minutes,
                    capacity, price_cents, walker_id, status, accepted_sizes, accepted_energy)
                VALUES (?, ?, 'STAFF_GUIDED', ?, ?, 60, 6, 1500, ?, 'COMPLETED',
                        ARRAY['MEDIUM']::text[], ARRAY['MEDIUM']::text[])
                RETURNING id
                """,
                Long.class,
                cityId,
                meetingPointId,
                "Walk " + UUID.randomUUID(),
                Timestamp.from(Instant.now().minus(2, ChronoUnit.DAYS)),
                walkerProfileId);
        bookingId = jdbc.queryForObject(
                """
                INSERT INTO bookings (walk_id, user_id, dog_id, status, price_cents)
                VALUES (?, ?, ?, 'COMPLETED', 1500) RETURNING id
                """,
                Long.class,
                walkId,
                ownerId,
                dogId);

        adminEmail = "admin-" + UUID.randomUUID() + "@example.com";
        adminId = insertUser(adminEmail);
        jdbc.update(
                "INSERT INTO profiles (user_id, first_name, last_name, city_id) VALUES (?, 'Ada', 'Admin', ?)",
                adminId,
                cityId);
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, 'USER'), (?, 'ADMIN')", adminId, adminId);
    }

    @Test
    void afterOwnerDeletion_participantRosterAndWalkViewsStayOk() throws Exception {
        String ownerToken = jwtService.createAccessToken(ownerId, ownerEmail, Set.of(Role.USER));
        mockMvc.perform(delete("/api/me/account").header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT dog_id FROM bookings WHERE id = ?", Long.class, bookingId)).isNull();

        String adminToken = jwtService.createAccessToken(adminId, adminEmail, Set.of(Role.USER, Role.ADMIN));
        mockMvc.perform(get("/api/walks/" + walkId + "/participants")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.participants[0].dogName").value("Chien supprimé"))
                .andExpect(jsonPath("$.participants[0].dogId").value((Object) null));
        mockMvc.perform(get("/api/attendance/walks/" + walkId + "/roster")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries[0].dogName").value("Chien supprimé"));
        mockMvc.perform(get("/api/walks/" + walkId).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/bookings").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    private long insertUser(String email) {
        return jdbc.queryForObject(
                """
                INSERT INTO users (email, password_hash, email_verified, enabled, deleted)
                VALUES (?, 'hash', TRUE, TRUE, FALSE) RETURNING id
                """,
                Long.class,
                email);
    }
}
