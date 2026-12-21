package com.barkwalk.auth.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.barkwalk.auth.jwt.JwtService;
import com.barkwalk.common.EmailSender;
import com.barkwalk.common.MailProperties;
import com.barkwalk.common.Role;
import com.barkwalk.support.PostgresTestcontainers;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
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
@Import(InvitationFlowIT.CapturingMailConfig.class)
class InvitationFlowIT {

    private static final Pattern TOKEN = Pattern.compile("[?&]token=([^\\s]+)");
    private static final String PASSWORD = "Secret12chars!";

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

    @Autowired
    private CapturingEmailSender emailSender;

    private String adminToken;

    @BeforeEach
    void seedAdmin() {
        emailSender.bodies.clear();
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
    }

    @Test
    void adminInviteCreatesAccountAndLogsIn() throws Exception {
        String email = "invite-" + UUID.randomUUID() + "@example.com";
        mockMvc.perform(post("/api/admin/invitations")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"firstName\":\"Ada\",\"lastName\":\"Lovelace\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("INVITE_SENT"));

        String raw = lastToken();
        mockMvc.perform(get("/api/auth/invitations").param("token", raw))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.firstName").value("Ada"));

        MvcResult accepted = mockMvc.perform(post("/api/auth/invitations/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"token":"%s","password":"%s","firstName":"Ada","lastName":"Lovelace","acceptTerms":true}
                                """
                                        .formatted(raw, PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();

        assertThat(jdbc.queryForObject("SELECT email_verified FROM users WHERE email = ?", Boolean.class, email))
                .isTrue();
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/invitations/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"token":"%s","password":"%s","firstName":"Ada","lastName":"Lovelace","acceptTerms":true}
                                """
                                        .formatted(raw, PASSWORD)))
                .andExpect(status().isBadRequest());
        assertThat(accepted.getResponse().getContentAsString()).contains("refreshToken");
    }

    @Test
    void existingAccountReceivesLoginLink() throws Exception {
        String email = "member-" + UUID.randomUUID() + "@example.com";
        jdbc.update(
                """
                INSERT INTO users (email, password_hash, email_verified, enabled, deleted)
                VALUES (?, 'hash', TRUE, TRUE, FALSE)
                """,
                email);
        jdbc.update(
                "INSERT INTO user_roles (user_id, role) SELECT id, 'USER' FROM users WHERE email = ?", email);

        mockMvc.perform(post("/api/admin/invitations")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("LOGIN_SENT"));

        String body = emailSender.bodies.get(emailSender.bodies.size() - 1);
        assertThat(body).contains("/auth/magic?token=");
        String raw = lastToken();
        mockMvc.perform(post("/api/auth/magic-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + raw + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void userCannotSendInvitations() throws Exception {
        mockMvc.perform(post("/api/admin/invitations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nobody@example.com\"}"))
                .andExpect(status().isUnauthorized());
    }

    private String lastToken() {
        assertThat(emailSender.bodies).isNotEmpty();
        String body = emailSender.bodies.get(emailSender.bodies.size() - 1);
        Matcher matcher = TOKEN.matcher(body);
        assertThat(matcher.find()).isTrue();
        return URLDecoder.decode(matcher.group(1), StandardCharsets.UTF_8);
    }

    static class CapturingEmailSender extends EmailSender {
        final List<String> bodies = new ArrayList<>();

        CapturingEmailSender(MailProperties mailProperties, JavaMailSender javaMailSender) {
            super(mailProperties, javaMailSender);
        }

        @Override
        public void send(String to, String subject, String textBody) {
            bodies.add(textBody);
        }

        @Override
        public void sendRequired(String to, String subject, String textBody) {
            send(to, subject, textBody);
        }
    }

    @TestConfiguration
    static class CapturingMailConfig {
        @Bean
        @Primary
        CapturingEmailSender capturingEmailSender(MailProperties mailProperties, JavaMailSender javaMailSender) {
            return new CapturingEmailSender(mailProperties, javaMailSender);
        }
    }
}
