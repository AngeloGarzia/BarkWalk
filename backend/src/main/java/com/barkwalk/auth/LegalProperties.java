package com.barkwalk.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

// Version courante des CGU enregistrée à l'inscription.
@ConfigurationProperties(prefix = "barkwalk.legal")
public class LegalProperties {
    private String termsVersion = "2026-12";

    public String getTermsVersion() {
        return termsVersion;
    }

    public void setTermsVersion(String termsVersion) {
        this.termsVersion = termsVersion;
    }
}
