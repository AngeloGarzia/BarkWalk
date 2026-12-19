package com.barkwalk.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

// URL publique du frontend, utilisée dans les liens d'e-mail.
@ConfigurationProperties(prefix = "barkwalk.app")
public class AppPublicUrlProperties {
    private String publicUrl = "http://localhost:4200";

    public String getPublicUrl() {
        return publicUrl;
    }

    public void setPublicUrl(String publicUrl) {
        this.publicUrl = publicUrl;
    }
}
