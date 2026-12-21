package com.barkwalk.common;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "barkwalk.mail")
public class MailProperties {
    private String from = "noreply@barkwalk.local";
    /** Adresse de réponse. Vide : contact@domaine si l'expéditeur est noreply@domaine. */
    private String replyTo = "";
    /** Clé API Brevo (optionnel si SMTP user/password déjà dans spring.mail). */
    private String brevoApiKey = "";
    private boolean enabled = true;

    public String getFrom() {
        return from;
    }

    public void setFrom(String from) {
        this.from = from;
    }

    public String getReplyTo() {
        return replyTo;
    }

    public void setReplyTo(String replyTo) {
        this.replyTo = replyTo;
    }

    public String getBrevoApiKey() {
        return brevoApiKey;
    }

    public void setBrevoApiKey(String brevoApiKey) {
        this.brevoApiKey = brevoApiKey;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }
}
