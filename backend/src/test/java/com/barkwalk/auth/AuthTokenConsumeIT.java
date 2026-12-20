package com.barkwalk.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.barkwalk.auth.domain.AuthTokenType;
import com.barkwalk.support.PostgresTestcontainers;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class AuthTokenConsumeIT {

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
    private AuthTokenService authTokenService;

    @Test
    void parallelConsumeAllowsOnlyOneSuccess() throws Exception {
        String email = "consume-" + UUID.randomUUID() + "@example.com";
        mockMvc.perform(MockMvcRequestBuilders.post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"email":"%s","password":"%s","firstName":"Ada","lastName":"Lovelace","acceptTerms":true}
                                """
                                        .formatted(email, PASSWORD)))
                .andReturn();

        Long userId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
        String raw = "parallel-token-" + UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO auth_tokens (user_id, type, token_hash, expires_at, created_at)
                VALUES (?, 'EMAIL_VERIFY', ?, NOW() + INTERVAL '1 day', NOW())
                """,
                userId,
                AuthTokenService.sha256(raw));

        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(2);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger invalid = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            futures.add(pool.submit(() -> {
                try {
                    start.await(5, TimeUnit.SECONDS);
                    authTokenService.consume(raw, AuthTokenType.EMAIL_VERIFY);
                    successes.incrementAndGet();
                } catch (ResponseStatusException ex) {
                    if (ex.getReason() != null && ex.getReason().toLowerCase().contains("invalide")) {
                        invalid.incrementAndGet();
                    } else {
                        throw ex;
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(ex);
                } finally {
                    done.countDown();
                }
            }));
        }
        start.countDown();
        assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
        for (Future<?> future : futures) {
            future.get(5, TimeUnit.SECONDS);
        }
        pool.shutdownNow();

        assertThat(successes.get()).isEqualTo(1);
        assertThat(invalid.get()).isEqualTo(1);
        Integer used = jdbc.queryForObject(
                "SELECT COUNT(*) FROM auth_tokens WHERE token_hash = ? AND used_at IS NOT NULL",
                Integer.class,
                AuthTokenService.sha256(raw));
        assertThat(used).isEqualTo(1);
    }
}
