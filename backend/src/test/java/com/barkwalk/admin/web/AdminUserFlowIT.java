package com.barkwalk.admin.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.barkwalk.auth.jwt.JwtService;
import com.barkwalk.common.Role;
import com.barkwalk.support.PostgresTestcontainers;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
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
class AdminUserFlowIT {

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

    private String adminToken;
    private Long memberId;

    @BeforeEach
    void seed() {
        String adminEmail = "admin-" + UUID.randomUUID() + "@example.com";
        Long adminId = jdbc.queryForObject(
                """
                INSERT INTO users (email, password_hash, email_verified, enabled, deleted)
                VALUES (?, 'hash', TRUE, TRUE, FALSE) RETURNING id
                """,
                Long.class,
                adminEmail);
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, 'USER'), (?, 'ADMIN')", adminId, adminId);
        adminToken = jwtService.createAccessToken(adminId, adminEmail, Set.of(Role.USER, Role.ADMIN));

        String memberEmail = "member-" + UUID.randomUUID() + "@example.com";
        memberId = jdbc.queryForObject(
                """
                INSERT INTO users (email, password_hash, email_verified, enabled, deleted)
                VALUES (?, 'hash', TRUE, TRUE, FALSE) RETURNING id
                """,
                Long.class,
                memberEmail);
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, 'USER')", memberId);
        jdbc.update(
                """
                INSERT INTO profiles (user_id, first_name, last_name, community_org_status, review_status)
                VALUES (?, 'Nina', 'Martin', 'NONE', 'VALIDATED')
                """,
                memberId);
    }

    @Test
    void adminCanSearchAndAssignRole() throws Exception {
        mockMvc.perform(get("/api/admin/users").param("q", "Nina").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].firstName").value("Nina"))
                .andExpect(jsonPath("$[0].roles[0]").value("USER"));

        mockMvc.perform(put("/api/admin/users/" + memberId + "/roles")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[\"USER\",\"WALKER_INDEP\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles").isArray())
                .andExpect(jsonPath("$.roles[?(@=='WALKER_INDEP')]").exists());
    }

    @Test
    void userCannotSearchAccounts() throws Exception {
        String email = "user-" + UUID.randomUUID() + "@example.com";
        Long userId = jdbc.queryForObject(
                """
                INSERT INTO users (email, password_hash, email_verified, enabled, deleted)
                VALUES (?, 'hash', TRUE, TRUE, FALSE) RETURNING id
                """,
                Long.class,
                email);
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, 'USER')", userId);
        String token = jwtService.createAccessToken(userId, email, Set.of(Role.USER));

        mockMvc.perform(get("/api/admin/users").param("q", "Nina").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }
}
