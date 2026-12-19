package com.barkwalk.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Refuse le démarrage si JWT / signature média sont absents ou trop courts hors profil {@code dev}.
 * En profil {@code prod}, refuse aussi les secrets Stripe, base et mail trop faibles ou absents.
 */
@Component
public class SecretStartupValidator implements ApplicationRunner {
    private static final int MIN_SECRET_LENGTH = 32;

    private final Environment environment;
    private final String jwtSecret;
    private final String storageSigningSecret;
    private final String stripeApiKey;
    private final String stripeWebhookSecret;
    private final String dbPassword;
    private final String brevoApiKey;
    private final String mailPassword;
    private final boolean mailEnabled;

    public SecretStartupValidator(
            Environment environment,
            @Value("${barkwalk.jwt.secret:}") String jwtSecret,
            @Value("${barkwalk.storage.signing-secret:}") String storageSigningSecret,
            @Value("${barkwalk.stripe.api-key:}") String stripeApiKey,
            @Value("${barkwalk.stripe.webhook-secret:}") String stripeWebhookSecret,
            @Value("${spring.datasource.password:}") String dbPassword,
            @Value("${barkwalk.mail.brevo-api-key:}") String brevoApiKey,
            @Value("${spring.mail.password:}") String mailPassword,
            @Value("${barkwalk.mail.enabled:true}") boolean mailEnabled) {
        this.environment = environment;
        this.jwtSecret = jwtSecret;
        this.storageSigningSecret = storageSigningSecret;
        this.stripeApiKey = stripeApiKey;
        this.stripeWebhookSecret = stripeWebhookSecret;
        this.dbPassword = dbPassword;
        this.brevoApiKey = brevoApiKey;
        this.mailPassword = mailPassword;
        this.mailEnabled = mailEnabled;
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean prod = hasProfile("prod");
        boolean dev = !prod && isDevLike();
        validate("barkwalk.jwt.secret / JWT_SECRET", jwtSecret, dev);
        validate("barkwalk.storage.signing-secret / STORAGE_SIGNING_SECRET", storageSigningSecret, dev);
        if (prod) {
            requirePresent("barkwalk.stripe.api-key / STRIPE_API_KEY", stripeApiKey);
            requirePresent("barkwalk.stripe.webhook-secret / STRIPE_WEBHOOK_SECRET", stripeWebhookSecret);
            requirePresent("spring.datasource.password / DB_PASSWORD", dbPassword);
            rejectWeak("barkwalk.stripe.api-key / STRIPE_API_KEY", stripeApiKey);
            rejectWeak("barkwalk.stripe.webhook-secret / STRIPE_WEBHOOK_SECRET", stripeWebhookSecret);
            rejectWeak("spring.datasource.password / DB_PASSWORD", dbPassword);
            if (mailEnabled) {
                boolean brevo = brevoApiKey != null && !brevoApiKey.isBlank();
                boolean smtp = mailPassword != null && !mailPassword.isBlank();
                if (!brevo && !smtp) {
                    throw new IllegalStateException(
                            "BREVO_API_KEY or MAIL_PASSWORD is required in prod when mail is enabled");
                }
                if (brevo) {
                    rejectWeak("barkwalk.mail.brevo-api-key / BREVO_API_KEY", brevoApiKey);
                }
            }
        }
    }

    private boolean hasProfile(String expected) {
        for (String profile : environment.getActiveProfiles()) {
            if (expected.equalsIgnoreCase(profile)) {
                return true;
            }
        }
        return false;
    }

    private boolean isDevLike() {
        for (String profile : environment.getActiveProfiles()) {
            if ("dev".equalsIgnoreCase(profile)
                    || "local".equalsIgnoreCase(profile)
                    || "test".equalsIgnoreCase(profile)) {
                return true;
            }
        }
        // Sans profil explicite (souvent local) : tolère les secrets de application-dev via spring.profiles.default.
        if (environment.getActiveProfiles().length == 0) {
            String def = environment.getProperty("spring.profiles.default", "");
            return def.contains("dev") || def.contains("local");
        }
        return false;
    }

    private static void validate(String name, String value, boolean allowWeakDev) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " is required (min " + MIN_SECRET_LENGTH + " chars)");
        }
        if (value.length() < MIN_SECRET_LENGTH) {
            throw new IllegalStateException(name + " must be at least " + MIN_SECRET_LENGTH + " characters");
        }
        if (!allowWeakDev) {
            rejectWeak(name, value);
        }
    }

    private static void requirePresent(String name, String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " is required in prod");
        }
    }

    private static void rejectWeak(String name, String value) {
        String lower = value.toLowerCase();
        if (lower.contains("change-me")
                || lower.contains("barkwalk-dev")
                || lower.contains("xxx")
                || "barkwalk".equals(lower)
                || "password".equals(lower)) {
            throw new IllegalStateException(name + " still uses a development default — set a strong secret");
        }
    }
}
