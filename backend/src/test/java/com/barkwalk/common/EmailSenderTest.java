package com.barkwalk.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;

class EmailSenderTest {

    @Test
    void toHtmlEscapesAndTurnsLinksIntoAnchors() {
        String html = EmailSender.toHtml(
                "Bonjour,\nOuvrez https://barkwalk.fr/auth/invite?token=abc_DEF-123\n");

        assertThat(html).contains("Bark &amp; Walk");
        assertThat(html).contains("href=\"https://barkwalk.fr/auth/invite?token=abc_DEF-123\"");
        assertThat(html).contains("Ouvrir le lien");
        assertThat(html).contains("#2d6133");
        assertThat(html).contains("#f28a1e");
        assertThat(html).contains("#ddebd6");
        String withAmp = EmailSender.toHtml("https://barkwalk.fr/auth/invite?token=ab&x=1");
        assertThat(withAmp).contains("href=\"https://barkwalk.fr/auth/invite?token=ab&amp;x=1\"");
        assertThat(html).contains("<br>");
        assertThat(html).doesNotContain("<script>");
    }

    @Test
    void toHtmlEscapesMarkupInTheBody() {
        String html = EmailSender.toHtml("A <b>test</b> & suite");
        assertThat(html).contains("A &lt;b&gt;test&lt;/b&gt; &amp; suite");
        assertThat(html).doesNotContain("Ouvrir le lien");
    }

    @Test
    void replyToFallsBackToContactWhenFromIsNoreply() {
        MailProperties properties = new MailProperties();
        properties.setFrom("noreply@barkwalk.fr");
        EmailSender sender = new EmailSender(properties, new JavaMailSenderImpl());
        assertThat(sender.replyToAddress()).isEqualTo("contact@barkwalk.fr");

        properties.setReplyTo("hello@barkwalk.fr");
        assertThat(sender.replyToAddress()).isEqualTo("hello@barkwalk.fr");
    }
}
