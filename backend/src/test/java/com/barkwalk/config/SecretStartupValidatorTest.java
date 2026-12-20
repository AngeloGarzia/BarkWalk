package com.barkwalk.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;

class SecretStartupValidatorTest {

    private final SecretStartupValidator validator = new SecretStartupValidator();
    private final SpringApplication application = new SpringApplication();

    @Test
    void prod_rejectsWeakJwtSecret() {
        MockEnvironment environment = prodEnvironment();
        environment.setProperty("barkwalk.jwt.secret", "barkwalk-dev-secret-key-change-me-32chars-min");
        assertThatThrownBy(() -> validator.postProcessEnvironment(environment, application))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }

    @Test
    void prod_rejectsStripeApiKeyWithoutSecretPrefix() {
        MockEnvironment environment = prodEnvironment();
        environment.setProperty("barkwalk.stripe.api-key", "pk_live_publishable_not_secret");
        environment.setProperty("stripe.api-key", "pk_live_publishable_not_secret");
        assertThatThrownBy(() -> validator.postProcessEnvironment(environment, application))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("STRIPE_API_KEY");
    }

    @Test
    void prod_rejectsWebhookSecretWithoutPrefix() {
        MockEnvironment environment = prodEnvironment();
        environment.setProperty("barkwalk.stripe.webhook-secret", "live_webhook_secret_value");
        environment.setProperty("stripe.webhook-secret", "live_webhook_secret_value");
        assertThatThrownBy(() -> validator.postProcessEnvironment(environment, application))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("STRIPE_WEBHOOK_SECRET");
    }

    @Test
    void prod_acceptsStrongSecrets() {
        MockEnvironment environment = prodEnvironment();
        assertThatCode(() -> validator.postProcessEnvironment(environment, application)).doesNotThrowAnyException();
    }

    @Test
    void withoutExplicitSafeProfile_rejectsWeakSecret() {
        MockEnvironment environment = strongEnvironmentWithoutProfile();
        environment.setProperty("barkwalk.jwt.secret", "barkwalk-dev-secret-key-change-me-32chars-min");
        environment.setProperty("spring.profiles.default", "dev");
        assertThatThrownBy(() -> validator.postProcessEnvironment(environment, application))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }

    @Test
    void withoutExplicitSafeProfile_rejectsDemoSeed() {
        MockEnvironment environment = strongEnvironmentWithoutProfile();
        environment.setProperty("barkwalk.demo.seed-users", "true");
        environment.setProperty("spring.profiles.default", "dev");
        assertThatThrownBy(() -> validator.postProcessEnvironment(environment, application))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("seed-users");
    }

    @Test
    void explicitDevProfile_allowsWeakSecretsAndSeed() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");
        environment.setProperty("barkwalk.jwt.secret", "barkwalk-dev-secret-key-change-me-32chars-min");
        environment.setProperty("barkwalk.storage.signing-secret", "barkwalk-dev-media-signing-secret-change-me");
        environment.setProperty("barkwalk.demo.seed-users", "true");
        assertThatCode(() -> validator.postProcessEnvironment(environment, application)).doesNotThrowAnyException();
    }

    @Test
    void prod_rejectsDemoSeed() {
        MockEnvironment environment = prodEnvironment();
        environment.setProperty("barkwalk.demo.seed-users", "true");
        assertThatThrownBy(() -> validator.postProcessEnvironment(environment, application))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("seed-users");
    }

    @Test
    void prod_rejectsCombinedDevProfile() {
        MockEnvironment environment = prodEnvironment();
        environment.setActiveProfiles("prod", "dev");
        assertThatThrownBy(() -> validator.postProcessEnvironment(environment, application))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("prod cannot be combined");
    }

    @Test
    void prod_rejectsCombinedLocalProfile() {
        MockEnvironment environment = prodEnvironment();
        environment.setActiveProfiles("prod", "local");
        assertThatThrownBy(() -> validator.postProcessEnvironment(environment, application))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("prod cannot be combined");
    }

    @Test
    void prod_rejectsCombinedTestProfile() {
        MockEnvironment environment = prodEnvironment();
        environment.setActiveProfiles("prod", "test");
        assertThatThrownBy(() -> validator.postProcessEnvironment(environment, application))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("prod cannot be combined");
    }

    private static MockEnvironment prodEnvironment() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        environment.setProperty("barkwalk.jwt.secret", "prod-jwt-secret-value-32chars-min!!");
        environment.setProperty("barkwalk.storage.signing-secret", "prod-storage-signing-secret-value-32");
        environment.setProperty("barkwalk.stripe.api-key", "sk_live_real_key");
        environment.setProperty("stripe.api-key", "sk_live_real_key");
        environment.setProperty("barkwalk.stripe.webhook-secret", "whsec_live_real_secret");
        environment.setProperty("stripe.webhook-secret", "whsec_live_real_secret");
        environment.setProperty("spring.datasource.password", "prod-db-password-strong");
        environment.setProperty("barkwalk.mail.brevo-api-key", "xkeysib-real-brevo-key");
        environment.setProperty("spring.mail.password", "");
        environment.setProperty("barkwalk.mail.enabled", "true");
        environment.setProperty("barkwalk.demo.seed-users", "false");
        environment.setProperty("wikimedia.contact-email", "ops@example.com");
        return environment;
    }

    @Test
    void prod_rejectsEmptyWikimediaContact() {
        MockEnvironment environment = prodEnvironment();
        environment.setProperty("wikimedia.contact-email", "");
        assertThatThrownBy(() -> validator.postProcessEnvironment(environment, application))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("WIKIMEDIA_CONTACT_EMAIL");
    }

    private static MockEnvironment strongEnvironmentWithoutProfile() {
        MockEnvironment environment = new MockEnvironment();
        environment.setProperty("barkwalk.jwt.secret", "prod-jwt-secret-value-32chars-min!!");
        environment.setProperty("barkwalk.storage.signing-secret", "prod-storage-signing-secret-value-32");
        environment.setProperty("barkwalk.demo.seed-users", "false");
        return environment;
    }
}
