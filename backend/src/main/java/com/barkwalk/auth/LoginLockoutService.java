package com.barkwalk.auth;

import com.barkwalk.common.AuditLog;
import com.barkwalk.common.AuditLogRepository;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;

// Verrouillage de connexion par couple e-mail + IP, avec alerte si un e-mail est attaqué depuis plusieurs IP.
@Service
public class LoginLockoutService {
    static final int PAIR_MAX_FAILURES = 5;
    static final long PAIR_LOCK_SECONDS = 15 * 60;
    static final int EMAIL_ALERT_FAILURES = 20;
    private static final int MAX_ENTRIES = 10_000;

    private final AuditLogRepository auditLogRepository;
    private final Map<String, PairState> pairs = lru();
    private final Map<String, EmailState> emails = lru();

    public LoginLockoutService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    public boolean isPairLocked(String email, String ip) {
        PairState state = pairs.get(pairKey(email, ip));
        return state != null && state.lockedUntil != null && state.lockedUntil.isAfter(Instant.now());
    }

    public synchronized void recordFailure(String email, String ip, Long userId) {
        Instant now = Instant.now();
        String key = pairKey(email, ip);
        PairState pair = pairs.computeIfAbsent(key, k -> new PairState());
        if (pair.lockedUntil != null && pair.lockedUntil.isAfter(now)) {
            return;
        }
        pair.failures++;
        if (pair.failures >= PAIR_MAX_FAILURES) {
            pair.lockedUntil = now.plusSeconds(PAIR_LOCK_SECONDS);
            pair.failures = 0;
        }

        EmailState emailState = emails.computeIfAbsent(normalize(email), k -> new EmailState());
        emailState.failures++;
        if (emailState.failures >= EMAIL_ALERT_FAILURES && !emailState.alerted) {
            emailState.alerted = true;
            AuditLog entry = new AuditLog();
            entry.setActorId(userId);
            entry.setAction("LOGIN_FAILURES_ALERT");
            entry.setEntityType("USER");
            entry.setEntityId(userId);
            entry.setDetails("20 échecs de connexion tous IP confondues");
            auditLogRepository.save(entry);
        }
    }

    public synchronized void recordSuccess(String email, String ip) {
        pairs.remove(pairKey(email, ip));
        emails.remove(normalize(email));
    }

    public synchronized void clearEmail(String email) {
        String normalized = normalize(email);
        emails.remove(normalized);
        pairs.entrySet().removeIf(e -> e.getKey().startsWith(normalized + "|"));
    }

    public long progressiveDelayMs(String email) {
        EmailState state = emails.get(normalize(email));
        if (state == null || state.failures < EMAIL_ALERT_FAILURES) {
            return 0L;
        }
        return Math.min(2000L, 100L * (state.failures - EMAIL_ALERT_FAILURES + 1));
    }

    public void applyProgressiveDelay(String email) {
        long delay = progressiveDelayMs(email);
        if (delay <= 0) {
            return;
        }
        try {
            Thread.sleep(delay);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static String pairKey(String email, String ip) {
        return normalize(email) + "|" + (ip == null || ip.isBlank() ? "unknown" : ip);
    }

    private static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase();
    }

    private static <T> Map<String, T> lru() {
        return Collections.synchronizedMap(new LinkedHashMap<>(256, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, T> eldest) {
                return size() > MAX_ENTRIES;
            }
        });
    }

    private static final class PairState {
        private int failures;
        private Instant lockedUntil;
    }

    private static final class EmailState {
        private int failures;
        private boolean alerted;
    }
}
