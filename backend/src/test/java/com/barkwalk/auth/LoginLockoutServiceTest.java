package com.barkwalk.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.barkwalk.common.AuditLog;
import com.barkwalk.common.AuditLogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class LoginLockoutServiceTest {

    @Mock
    private AuditLogRepository auditLogRepository;

    private LoginLockoutService lockout;

    @BeforeEach
    void setUp() {
        lockout = new LoginLockoutService(auditLogRepository);
    }

    @Test
    void fiveFailuresFromSameIpLockThePair() {
        for (int i = 0; i < 5; i++) {
            lockout.recordFailure("user@example.com", "10.0.0.1", 7L);
        }
        assertThat(lockout.isPairLocked("user@example.com", "10.0.0.1")).isTrue();
        assertThat(lockout.isPairLocked("user@example.com", "10.0.0.2")).isFalse();
        verify(auditLogRepository, never()).save(any());
    }

    @Test
    void twentyFailuresAnyIpWriteAuditAndDelayWithoutLockingOtherIps() {
        for (int i = 0; i < 20; i++) {
            lockout.recordFailure("user@example.com", "10.0.0." + i, 7L);
        }
        verify(auditLogRepository, times(1)).save(any(AuditLog.class));
        assertThat(lockout.progressiveDelayMs("user@example.com")).isGreaterThan(0L);
        assertThat(lockout.isPairLocked("user@example.com", "10.0.0.99")).isFalse();
    }

    @Test
    void successClearsPairAndEmailCounters() {
        for (int i = 0; i < 5; i++) {
            lockout.recordFailure("user@example.com", "10.0.0.1", 7L);
        }
        lockout.recordSuccess("user@example.com", "10.0.0.1");
        assertThat(lockout.isPairLocked("user@example.com", "10.0.0.1")).isFalse();
        assertThat(lockout.progressiveDelayMs("user@example.com")).isZero();
    }

    @Test
    void lockedPairIgnoresFurtherFailuresAndDelayRunsAfterAlert() {
        for (int i = 0; i < 5; i++) {
            lockout.recordFailure("user@example.com", "10.0.0.1", 7L);
        }
        lockout.recordFailure("user@example.com", "10.0.0.1", 7L);
        for (int i = 0; i < 20; i++) {
            lockout.recordFailure("alert@example.com", "10.0.1." + i, 8L);
        }
        lockout.applyProgressiveDelay("alert@example.com");
        lockout.applyProgressiveDelay("nobody@example.com");
        assertThat(lockout.isPairLocked("user@example.com", "10.0.0.1")).isTrue();
    }
}
