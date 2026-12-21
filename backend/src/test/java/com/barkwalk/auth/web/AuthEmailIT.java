package com.barkwalk.auth.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.barkwalk.common.EmailSender;
import com.barkwalk.common.MailProperties;
import com.barkwalk.support.PostgresTestcontainers;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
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
@Import(AuthEmailIT.CapturingMailConfig.class)
class AuthEmailIT {

    private static final Pattern TOKEN = Pattern.compile("[?&]token=([^\\s]+)");
    private static final Pattern ACCESS = Pattern.compile("\"accessToken\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern REFRESH = Pattern.compile("\"refreshToken\"\\s*:\\s*\"([^\"]+)\"");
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
    private CapturingEmailSender emailSender;

    @BeforeEach
    void clearMail() {
        emailSender.bodies.clear();
    }

    @Test
    void expiredReusedAndForgedTokensAreRejected() throws Exception {
        String email = uniqueEmail();
        register(email);
        String raw = lastToken();

        jdbc.update("UPDATE auth_tokens SET expires_at = NOW() - INTERVAL '1 hour'");
        mockMvc.perform(get("/api/auth/verify-email").param("token", raw)).andExpect(status().isBadRequest());

        jdbc.update("UPDATE auth_tokens SET expires_at = NOW() + INTERVAL '1 day', used_at = NULL");
        mockMvc.perform(get("/api/auth/verify-email").param("token", raw)).andExpect(status().isNoContent());
        mockMvc.perform(post("/api/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + raw + "\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/auth/verify-email").param("token", "forged-token-value"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unverifiedEmailCannotBook() throws Exception {
        String email = uniqueEmail();
        register(email);
        String tokens = login(email);
        mockMvc.perform(post("/api/bookings")
                        .header("Authorization", "Bearer " + jsonField(ACCESS, tokens))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"walkId\":1,\"dogId\":1,\"communityAck\":false,\"trial\":false}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Email non vérifié"));
    }

    @Test
    void passwordResetRevokesSessions() throws Exception {
        String email = uniqueEmail();
        register(email);
        String verify = lastToken();
        mockMvc.perform(get("/api/auth/verify-email").param("token", verify)).andExpect(status().isNoContent());

        String registered = login(email);
        String refresh = jsonField(REFRESH, registered);

        mockMvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isAccepted());
        mockMvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nobody-" + UUID.randomUUID() + "@example.com\"}"))
                .andExpect(status().isAccepted());

        String reset = lastToken();
        mockMvc.perform(post("/api/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + reset + "\",\"password\":\"NewSecret12ch!\"}"))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refresh + "\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + jsonField(REFRESH, registered) + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    private void register(String email) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"email":"%s","password":"%s","firstName":"Ada","lastName":"Lovelace","acceptTerms":true}
                                """
                                        .formatted(email, PASSWORD)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value("Vérifiez votre boîte mail"));
    }

    private String login(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return result.getResponse().getContentAsString();
    }

    private static String jsonField(Pattern pattern, String json) {
        Matcher matcher = pattern.matcher(json);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private String lastToken() {
        assertThat(emailSender.bodies).isNotEmpty();
        String body = emailSender.bodies.get(emailSender.bodies.size() - 1);
        Matcher matcher = TOKEN.matcher(body);
        assertThat(matcher.find()).isTrue();
        return URLDecoder.decode(matcher.group(1), StandardCharsets.UTF_8);
    }

    private static String uniqueEmail() {
        return "auth-" + UUID.randomUUID() + "@example.com";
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
