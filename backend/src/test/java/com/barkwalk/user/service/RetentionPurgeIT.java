package com.barkwalk.user.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.barkwalk.config.MutableClock;
import com.barkwalk.support.PostgresTestcontainers;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class RetentionPurgeIT {

    static final Instant NOW = Instant.parse("2026-06-15T03:15:00Z");

    @Container
    static final PostgreSQLContainer<?> POSTGRES = PostgresTestcontainers.create();

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        PostgresTestcontainers.register(registry, POSTGRES);
        registry.add("barkwalk.mail.enabled", () -> "false");
        registry.add("barkwalk.jobs.retention.enabled", () -> "false");
    }

    @Autowired
    private RetentionPurgeService retentionPurgeService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MutableClock clock;

    @BeforeEach
    void freezeClock() {
        clock.setDelegate(Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @AfterEach
    void restoreClock() {
        clock.setDelegate(Clock.systemUTC());
    }

    @Test
    void inactiveAccountIsAnonymizedActiveAccountIsKeptAndMessagesPurgeAtExactThreshold() {
        long inactiveId = insertUser("inactive-" + UUID.randomUUID() + "@example.com", NOW.minus(1100, ChronoUnit.DAYS));
        long activeId = insertUser("active-" + UUID.randomUUID() + "@example.com", NOW.minus(2, ChronoUnit.DAYS));

        long conversationId = jdbc.queryForObject(
                "INSERT INTO conversations (conversation_type) VALUES ('DIRECT') RETURNING id", Long.class);
        jdbc.update(
                "INSERT INTO conversation_members (conversation_id, user_id) VALUES (?, ?), (?, ?)",
                conversationId,
                inactiveId,
                conversationId,
                activeId);
        jdbc.update(
                "INSERT INTO messages (conversation_id, sender_id, body, created_at) VALUES (?, ?, 'old-exact', ?)",
                conversationId,
                activeId,
                Timestamp.from(NOW.minus(730, ChronoUnit.DAYS)));
        jdbc.update(
                "INSERT INTO messages (conversation_id, sender_id, body, created_at) VALUES (?, ?, 'keep-recent', ?)",
                conversationId,
                activeId,
                Timestamp.from(NOW.minus(729, ChronoUnit.DAYS)));

        retentionPurgeService.purge();

        assertThat(jdbc.queryForObject("SELECT deleted FROM users WHERE id = ?", Boolean.class, inactiveId))
                .isTrue();
        assertThat(jdbc.queryForObject("SELECT deleted FROM users WHERE id = ?", Boolean.class, activeId))
                .isFalse();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM messages WHERE body = 'old-exact'", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM messages WHERE body = 'keep-recent'", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM audit_log WHERE action = 'RETENTION_PURGE'", Integer.class))
                .isGreaterThanOrEqualTo(1);
        String details = jdbc.queryForObject(
                "SELECT details FROM audit_log WHERE action = 'RETENTION_PURGE' ORDER BY id DESC LIMIT 1",
                String.class);
        assertThat(details).doesNotContain("@example.com");
        assertThat(details).contains("accounts=");
    }

    private long insertUser(String email, Instant lastLogin) {
        return jdbc.queryForObject(
                """
                INSERT INTO users (email, password_hash, email_verified, enabled, deleted, last_login_at, created_at)
                VALUES (?, 'hash', TRUE, TRUE, FALSE, ?, ?) RETURNING id
                """,
                Long.class,
                email,
                Timestamp.from(lastLogin),
                Timestamp.from(lastLogin));
    }
}
