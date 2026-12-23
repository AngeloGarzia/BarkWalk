package com.barkwalk.auth.ratelimit;

import com.barkwalk.common.SecurityUtils;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

// Limitation de débit sur les routes sensibles (auth, etc.).
@Component
public class RateLimitFilter extends OncePerRequestFilter {
    private static final int MAX_BUCKETS = 10_000;

    private final Map<String, Bucket> buckets = Collections.synchronizedMap(new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bucket> eldest) {
            return size() > MAX_BUCKETS;
        }
    });

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        Limit limit = resolveLimit(request);
        if (limit != null) {
            String key = limit.keyPrefix() + ":" + limit.name();
            if (!tryConsume(key, limit.capacity(), limit.window(), response)) {
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    private Limit resolveLimit(HttpServletRequest request) {
        String path = request.getRequestURI();
        String method = request.getMethod();
        if (path.startsWith("/api/auth/login")
                || path.startsWith("/api/auth/register")
                || path.startsWith("/api/auth/magic-link")
                || path.startsWith("/api/auth/magic-login")
                || path.startsWith("/api/auth/resend-verification")
                || path.startsWith("/api/auth/forgot-password")
                || path.startsWith("/api/auth/reset-password")
                || path.startsWith("/api/auth/verify-email")
                || path.startsWith("/api/auth/invitations")) {
            return new Limit(path, clientKey(request), 20, Duration.ofMinutes(1));
        }
        if (HttpMethod.POST.matches(method) && path.startsWith("/api/admin/invitations")) {
            return new Limit("admin-invitations", actorKey(request), 30, Duration.ofHours(1));
        }
        if (HttpMethod.POST.matches(method) && path.startsWith("/api/auth/refresh")) {
            return new Limit("refresh", clientKey(request), 30, Duration.ofMinutes(1));
        }
        if (HttpMethod.POST.matches(method) && "/api/bookings".equals(path)) {
            return new Limit("bookings", actorKey(request), 20, Duration.ofMinutes(1));
        }
        if (HttpMethod.POST.matches(method) && path.matches("/api/bookings/\\d+/checkout")) {
            return new Limit("booking-checkout", actorKey(request), 10, Duration.ofMinutes(1));
        }
        if (HttpMethod.POST.matches(method) && "/api/memberships/checkout".equals(path)) {
            return new Limit("membership-checkout", actorKey(request), 10, Duration.ofMinutes(1));
        }
        if (HttpMethod.POST.matches(method) && "/api/reports".equals(path)) {
            return new Limit("reports", actorKey(request), 10, Duration.ofHours(1));
        }
        if (HttpMethod.GET.matches(method) && "/api/web-images/thumb".equals(path)) {
            return new Limit("web-image-thumbs", clientKey(request), 60, Duration.ofMinutes(1));
        }
        if (HttpMethod.GET.matches(method) && path.startsWith("/api/media/")) {
            return new Limit("media", clientKey(request), 300, Duration.ofMinutes(1));
        }
        if (HttpMethod.GET.matches(method) && path.startsWith("/api/web-images")) {
            return new Limit("web-images", actorKey(request), 20, Duration.ofMinutes(1));
        }
        if (HttpMethod.POST.matches(method) && path.matches("/api/walks/\\d+/photos/from-web")) {
            return new Limit("web-image-import", actorKey(request), 10, Duration.ofHours(1));
        }
        if (HttpMethod.POST.matches(method) && path.contains("/photos")) {
            return new Limit("photos", actorKey(request), 20, Duration.ofHours(1));
        }
        if (HttpMethod.POST.matches(method) && path.startsWith("/api/messaging")) {
            return new Limit("messaging", actorKey(request), 60, Duration.ofMinutes(1));
        }
        if (HttpMethod.POST.matches(method) && "/api/meeting-points".equals(path)) {
            return new Limit("meeting-points", actorKey(request), 20, Duration.ofDays(1));
        }
        return null;
    }

    private boolean tryConsume(String key, long capacity, Duration window, HttpServletResponse response)
            throws IOException {
        Bucket bucket = buckets.computeIfAbsent(key, k -> Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(capacity).refillGreedy(capacity, window).build())
                .build());
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) {
            return true;
        }
        long retryAfter = Math.max(1, TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()));
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader("Retry-After", String.valueOf(retryAfter));
        response.getWriter().write("Too many requests");
        return false;
    }

    private String actorKey(HttpServletRequest request) {
        Long userId = SecurityUtils.currentUserIdOrNull();
        if (userId != null) {
            return "user:" + userId;
        }
        return "ip:" + clientKey(request);
    }

    /**
     * IP cliente déjà normalisée par {@code server.forward-headers-strategy} (Caddy / Tomcat).
     * Ne lit pas X-Forwarded-For brut : un client pourrait le forger.
     */
    private static String clientKey(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote;
    }

    private record Limit(String name, String keyPrefix, long capacity, Duration window) {}
}
