package com.barkwalk.auth.ratelimit;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

// Limite les e-mails transactionnels par destinataire, sans révéler l'existence du compte.
@Component
public class RecipientEmailRateLimiter {
    public enum Kind {
        FORGOT_PASSWORD,
        RESEND_VERIFICATION,
        EXISTING_ACCOUNT,
        INVITATION
    }

    private static final Logger log = LoggerFactory.getLogger(RecipientEmailRateLimiter.class);
    private static final int MAX_BUCKETS = 10_000;
    private static final int PER_TYPE_PER_HOUR = 3;
    private static final int TOTAL_PER_DAY = 10;

    private final Map<String, Bucket> typeBuckets = lru();
    private final Map<String, Bucket> dailyBuckets = lru();

    public synchronized boolean tryAcquire(String email, Kind kind) {
        String hash = sha256(normalize(email));
        Bucket typeBucket = typeBuckets.computeIfAbsent(hash + ":" + kind.name(), k -> hourlyBucket());
        Bucket dailyBucket = dailyBuckets.computeIfAbsent(hash, k -> dailyBucket());
        if (typeBucket.getAvailableTokens() < 1 || dailyBucket.getAvailableTokens() < 1) {
            log.warn("Recipient email rate limit reached kind={} key={}", kind, hash.substring(0, 12));
            return false;
        }
        typeBucket.tryConsume(1);
        dailyBucket.tryConsume(1);
        return true;
    }

    private static Bucket hourlyBucket() {
        return Bucket.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(PER_TYPE_PER_HOUR)
                        .refillGreedy(PER_TYPE_PER_HOUR, Duration.ofHours(1))
                        .build())
                .build();
    }

    private static Bucket dailyBucket() {
        return Bucket.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(TOTAL_PER_DAY)
                        .refillGreedy(TOTAL_PER_DAY, Duration.ofDays(1))
                        .build())
                .build();
    }

    private static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase();
    }

    static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static <T> Map<String, T> lru() {
        return Collections.synchronizedMap(new LinkedHashMap<>(256, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, T> eldest) {
                return size() > MAX_BUCKETS;
            }
        });
    }
}
