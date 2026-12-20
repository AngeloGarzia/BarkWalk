package com.barkwalk.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.barkwalk.common.AuditLog;
import com.barkwalk.common.AuditLogRepository;
import com.barkwalk.config.MutableClock;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class LoginLockoutServiceTest {

    private static final Instant START = Instant.parse("2026-06-01T10:00:00Z");

    @Mock
    private AuditLogRepository auditLogRepository;

    private MutableClock clock;
    private LoginLockoutService lockout;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Clock.fixed(START, ZoneOffset.UTC));
        lockout = new LoginLockoutService(auditLogRepository, clock);
    }

    @Test
    void fiveFailuresFromSameIpLockThePair() {
        failPair("user@example.com", "10.0.0.1", 5);
        assertThat(lockout.isPairLocked("user@example.com", "10.0.0.1")).isTrue();
        assertThat(lockout.isPairLocked("user@example.com", "10.0.0.2")).isFalse();
        verify(auditLogRepository, never()).save(any());
    }

    @Test
    void twentyFailuresAnyIpWriteAuditWithoutLockingOtherIps() {
        for (int i = 0; i < 20; i++) {
            lockout.recordFailure("user@example.com", "10.0.0." + i, 7L);
        }
        verify(auditLogRepository, times(1)).save(any(AuditLog.class));
        assertThat(lockout.isPairLocked("user@example.com", "10.0.0.99")).isFalse();
    }

    @Test
    void successClearsPairAndEmailCounters() {
        failPair("user@example.com", "10.0.0.1", 5);
        lockout.recordSuccess("user@example.com", "10.0.0.1");
        assertThat(lockout.isPairLocked("user@example.com", "10.0.0.1")).isFalse();
    }

    @Test
    void lockedPairIgnoresFurtherFailures() {
        failPair("user@example.com", "10.0.0.1", 5);
        lockout.recordFailure("user@example.com", "10.0.0.1", 7L);
        assertThat(lockout.isPairLocked("user@example.com", "10.0.0.1")).isTrue();
    }

    @Test
    void sixthCheckReturnsImmediatelyWhenPairIsLocked() {
        failPair("user@example.com", "10.0.0.1", 5);
        long started = System.nanoTime();
        boolean locked = lockout.isPairLocked("user@example.com", "10.0.0.1");
        long elapsedMs = Duration.ofNanos(System.nanoTime() - started).toMillis();
        assertThat(locked).isTrue();
        assertThat(elapsedMs).isLessThan(100L);
    }

    @Test
    void unlocksAfterLockDurationUsingClock() {
        failPair("user@example.com", "10.0.0.1", 5);
        clock.setDelegate(Clock.fixed(START.plusSeconds(LoginLockoutService.FIRST_LOCK_SECONDS - 1), ZoneOffset.UTC));
        assertThat(lockout.isPairLocked("user@example.com", "10.0.0.1")).isTrue();

        clock.setDelegate(Clock.fixed(START.plusSeconds(LoginLockoutService.FIRST_LOCK_SECONDS), ZoneOffset.UTC));
        assertThat(lockout.isPairLocked("user@example.com", "10.0.0.1")).isFalse();
    }

    @Test
    void subsequentLocksGrowToThirtyThenSixtyMinutes() {
        failPair("user@example.com", "10.0.0.1", 5);
        clock.setDelegate(Clock.fixed(START.plusSeconds(LoginLockoutService.FIRST_LOCK_SECONDS), ZoneOffset.UTC));
        failPair("user@example.com", "10.0.0.1", 5);
        Instant secondLockStart = clock.instant();
        clock.setDelegate(Clock.fixed(secondLockStart.plusSeconds(LoginLockoutService.SECOND_LOCK_SECONDS - 1), ZoneOffset.UTC));
        assertThat(lockout.isPairLocked("user@example.com", "10.0.0.1")).isTrue();
        clock.setDelegate(Clock.fixed(secondLockStart.plusSeconds(LoginLockoutService.SECOND_LOCK_SECONDS), ZoneOffset.UTC));
        assertThat(lockout.isPairLocked("user@example.com", "10.0.0.1")).isFalse();

        failPair("user@example.com", "10.0.0.1", 5);
        Instant thirdLockStart = clock.instant();
        clock.setDelegate(Clock.fixed(thirdLockStart.plusSeconds(LoginLockoutService.MAX_LOCK_SECONDS - 1), ZoneOffset.UTC));
        assertThat(lockout.isPairLocked("user@example.com", "10.0.0.1")).isTrue();
        clock.setDelegate(Clock.fixed(thirdLockStart.plusSeconds(LoginLockoutService.MAX_LOCK_SECONDS), ZoneOffset.UTC));
        assertThat(lockout.isPairLocked("user@example.com", "10.0.0.1")).isFalse();
    }

    @Test
    void failureOnAnotherEmailIpPairIsUnaffected() {
        failPair("user@example.com", "10.0.0.1", 5);
        lockout.recordFailure("other@example.com", "10.0.0.1", 8L);
        lockout.recordFailure("user@example.com", "10.0.0.9", 7L);
        assertThat(lockout.isPairLocked("other@example.com", "10.0.0.1")).isFalse();
        assertThat(lockout.isPairLocked("user@example.com", "10.0.0.9")).isFalse();
        assertThat(lockout.isPairLocked("user@example.com", "10.0.0.1")).isTrue();
    }

    private void failPair(String email, String ip, int times) {
        for (int i = 0; i < times; i++) {
            lockout.recordFailure(email, ip, 7L);
        }
    }
}
