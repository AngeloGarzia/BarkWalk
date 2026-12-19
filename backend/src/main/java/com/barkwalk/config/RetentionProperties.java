package com.barkwalk.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

// Activation du job quotidien de purge RGPD.
@ConfigurationProperties(prefix = "barkwalk.jobs.retention")
public class RetentionProperties {
    private boolean enabled = true;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }
}
