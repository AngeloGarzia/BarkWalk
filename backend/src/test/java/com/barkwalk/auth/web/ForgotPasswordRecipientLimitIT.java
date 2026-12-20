package com.barkwalk.auth.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.barkwalk.common.EmailSender;
import com.barkwalk.common.MailProperties;
import com.barkwalk.support.PostgresTestcontainers;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
@Import(ForgotPasswordRecipientLimitIT.CapturingMailConfig.class)
class ForgotPasswordRecipientLimitIT {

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
    private CapturingEmailSender emailSender;

    @BeforeEach
    void clearMail() {
        emailSender.messages.clear();
    }

    @Test
    void fourthForgotPasswordDoesNotSendAndKeepsNeutralResponse() throws Exception {
        String email = uniqueEmail();
        String other = uniqueEmail();
        register(email);
        register(other);
        emailSender.messages.clear();

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(forgot(email)).andExpect(status().isAccepted());
        }
        assertThat(resetMailsFor(email)).isEqualTo(3);

        mockMvc.perform(forgot(email)).andExpect(status().isAccepted());
        assertThat(resetMailsFor(email)).isEqualTo(3);

        mockMvc.perform(forgot(other)).andExpect(status().isAccepted());
        assertThat(resetMailsFor(other)).isEqualTo(1);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder forgot(String email) {
        return post("/api/auth/forgot-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\"}");
    }

    private void register(String email) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"email":"%s","password":"%s","firstName":"Ada","lastName":"Lovelace","acceptTerms":true}
                                """
                                        .formatted(email, PASSWORD)))
                .andExpect(status().isCreated());
    }

    private long resetMailsFor(String email) {
        return emailSender.messages.stream()
                .filter(m -> email.equals(m.to()) && m.subject().contains("Réinitialisation"))
                .count();
    }

    private static String uniqueEmail() {
        return "reset-" + UUID.randomUUID() + "@example.com";
    }

    record SentMail(String to, String subject) {}

    static class CapturingEmailSender extends EmailSender {
        final List<SentMail> messages = new ArrayList<>();

        CapturingEmailSender(MailProperties mailProperties, JavaMailSender javaMailSender) {
            super(mailProperties, javaMailSender);
        }

        @Override
        public void send(String to, String subject, String textBody) {
            messages.add(new SentMail(to, subject));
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
