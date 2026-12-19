package com.barkwalk.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;

@ExtendWith(MockitoExtension.class)
class SecretStartupValidatorTest {

    @Mock
    private Environment environment;

    @Test
    void prod_rejectsWeakJwtSecret() {
        when(environment.getActiveProfiles()).thenReturn(new String[] {"prod"});
        SecretStartupValidator validator = validator(
                "barkwalk-dev-secret-key-change-me-32chars-min",
                "prod-storage-signing-secret-value-32",
                "sk_live_real_key",
                "whsec_live_real_secret",
                "prod-db-password-strong",
                "xkeysib-real-brevo-key",
                "");
        assertThatThrownBy(() -> validator.run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }

    @Test
    void prod_acceptsStrongSecrets() {
        when(environment.getActiveProfiles()).thenReturn(new String[] {"prod"});
        SecretStartupValidator validator = validator(
                "prod-jwt-secret-value-32chars-min!!",
                "prod-storage-signing-secret-value-32",
                "sk_live_real_key",
                "whsec_live_real_secret",
                "prod-db-password-strong",
                "xkeysib-real-brevo-key",
                "");
        assertThatCode(() -> validator.run(null)).doesNotThrowAnyException();
    }

    private SecretStartupValidator validator(
            String jwt,
            String storage,
            String stripeKey,
            String webhook,
            String dbPassword,
            String brevo,
            String mailPassword) {
        return new SecretStartupValidator(
                environment, jwt, storage, stripeKey, webhook, dbPassword, brevo, mailPassword, true);
    }
}
