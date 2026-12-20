package com.barkwalk.config;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * Refuse le démarrage si JWT / signature média sont absents ou trop courts hors profil
 * {@code dev}, {@code local} ou {@code test} explicite. Refuse aussi le seed démo hors de ces profils.
 * Refuse le démarrage si {@code prod} est combiné avec {@code dev}, {@code local} ou {@code test}.
 * En profil {@code prod}, refuse les secrets Stripe, base et mail trop faibles ou absents.
 * S'exécute avant Flyway / JPA pour échouer tout de suite, même si la base n'est pas joignable.
 */
public class SecretStartupValidator implements EnvironmentPostProcessor, Ordered {
    private static final int MIN_SECRET_LENGTH = 32;

    @Override
    public int getOrder() {
        // Après ConfigDataEnvironmentPostProcessor : application-*.yml et profils sont déjà résolus.
        return Ordered.LOWEST_PRECEDENCE;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        boolean prod = hasProfile(environment, "prod");
        boolean explicitSafe = hasExplicitSafeProfile(environment);
        if (prod && explicitSafe) {
            throw new IllegalStateException(
                    "prod cannot be combined with the dev, local or test profiles");
        }
        validate("barkwalk.jwt.secret / JWT_SECRET", environment.getProperty("barkwalk.jwt.secret", ""), explicitSafe);
        validate(
                "barkwalk.storage.signing-secret / STORAGE_SIGNING_SECRET",
                environment.getProperty("barkwalk.storage.signing-secret", ""),
                explicitSafe);
        boolean seedUsers = environment.getProperty("barkwalk.demo.seed-users", Boolean.class, false);
        if (seedUsers && !explicitSafe) {
            throw new IllegalStateException(
                    "barkwalk.demo.seed-users is only allowed with an explicit dev, local or test profile");
        }
        if (prod) {
            String stripeApiKey = firstPresent(
                    environment.getProperty("stripe.api-key", ""),
                    environment.getProperty("barkwalk.stripe.api-key", ""));
            String stripeWebhookSecret = firstPresent(
                    environment.getProperty("stripe.webhook-secret", ""),
                    environment.getProperty("barkwalk.stripe.webhook-secret", ""));
            String dbPassword = environment.getProperty("spring.datasource.password", "");
            String brevoApiKey = environment.getProperty("barkwalk.mail.brevo-api-key", "");
            String mailPassword = environment.getProperty("spring.mail.password", "");
            boolean mailEnabled = environment.getProperty("barkwalk.mail.enabled", Boolean.class, true);
            requirePresent("barkwalk.stripe.api-key / STRIPE_API_KEY", stripeApiKey);
            requirePresent("barkwalk.stripe.webhook-secret / STRIPE_WEBHOOK_SECRET", stripeWebhookSecret);
            requirePresent("spring.datasource.password / DB_PASSWORD", dbPassword);
            rejectWeak("barkwalk.stripe.api-key / STRIPE_API_KEY", stripeApiKey);
            rejectWeak("barkwalk.stripe.webhook-secret / STRIPE_WEBHOOK_SECRET", stripeWebhookSecret);
            requireStripeApiKey(stripeApiKey);
            requireWebhookSecret(stripeWebhookSecret);
            rejectWeak("spring.datasource.password / DB_PASSWORD", dbPassword);
            requirePresent(
                    "wikimedia.contact-email / WIKIMEDIA_CONTACT_EMAIL",
                    environment.getProperty("wikimedia.contact-email", ""));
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

    private static boolean hasProfile(ConfigurableEnvironment environment, String expected) {
        for (String profile : environment.getActiveProfiles()) {
            if (expected.equalsIgnoreCase(profile)) {
                return true;
            }
        }
        String active = environment.getProperty("spring.profiles.active", "");
        return active.toLowerCase().contains(expected);
    }

    private static boolean hasExplicitSafeProfile(ConfigurableEnvironment environment) {
        for (String profile : environment.getActiveProfiles()) {
            if ("dev".equalsIgnoreCase(profile)
                    || "local".equalsIgnoreCase(profile)
                    || "test".equalsIgnoreCase(profile)) {
                return true;
            }
        }
        String active = environment.getProperty("spring.profiles.active", "");
        if (active == null || active.isBlank()) {
            return false;
        }
        for (String profile : active.split(",")) {
            String trimmed = profile.trim();
            if ("dev".equalsIgnoreCase(trimmed)
                    || "local".equalsIgnoreCase(trimmed)
                    || "test".equalsIgnoreCase(trimmed)) {
                return true;
            }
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

    private static String firstPresent(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary;
        }
        return fallback == null ? "" : fallback;
    }

    private static void requireStripeApiKey(String value) {
        if (value == null || !(value.startsWith("sk_live_") || value.startsWith("sk_test_"))) {
            throw new IllegalStateException("STRIPE_API_KEY must be a secret key starting with sk_live_ or sk_test_");
        }
    }

    private static void requireWebhookSecret(String value) {
        if (value == null || !value.startsWith("whsec_")) {
            throw new IllegalStateException("STRIPE_WEBHOOK_SECRET must start with whsec_");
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
