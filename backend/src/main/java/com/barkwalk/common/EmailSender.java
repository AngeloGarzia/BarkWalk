package com.barkwalk.common;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

// Envoi email via Brevo API (prioritaire) ou SMTP Spring Mail (Mailhog / Brevo SMTP).
@Component
public class EmailSender {
    private static final Logger log = LoggerFactory.getLogger(EmailSender.class);
    private static final String BREVO_URL = "https://api.brevo.com/v3/smtp/email";
    private static final Pattern URL = Pattern.compile("https?://[^\\s]+");
    private static final String SENDER_NAME = "Bark & Walk";

    private final MailProperties mailProperties;
    private final JavaMailSender javaMailSender;

    public EmailSender(MailProperties mailProperties, JavaMailSender javaMailSender) {
        this.mailProperties = mailProperties;
        this.javaMailSender = javaMailSender;
    }

    public void send(String to, String subject, String textBody) {
        deliver(to, subject, textBody);
    }

    public void sendRequired(String to, String subject, String textBody) {
        if (!deliver(to, subject, textBody)) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "L'e-mail n'a pas pu être envoyé");
        }
    }

    private boolean deliver(String to, String subject, String textBody) {
        if (to == null || to.isBlank()) {
            log.warn("Skip email: empty recipient subject={}", subject);
            return false;
        }
        if (!mailProperties.isEnabled()) {
            log.info("EMAIL disabled: to={} subject={}", to, subject);
            return false;
        }
        if (mailProperties.getBrevoApiKey() != null && !mailProperties.getBrevoApiKey().isBlank()) {
            return sendViaBrevo(to, subject, textBody);
        }
        return sendViaSmtp(to, subject, textBody);
    }

    private boolean sendViaBrevo(String to, String subject, String textBody) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("sender", Map.of("email", mailProperties.getFrom(), "name", SENDER_NAME));
            payload.put("to", List.of(Map.of("email", to)));
            payload.put("replyTo", Map.of("email", replyToAddress(), "name", SENDER_NAME));
            payload.put("subject", subject);
            payload.put("textContent", textBody);
            payload.put("htmlContent", toHtml(textBody));
            RestClient.create()
                    .post()
                    .uri(BREVO_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("api-key", mailProperties.getBrevoApiKey())
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();
            log.info("EMAIL Brevo sent to={} subject={}", to, subject);
            return true;
        } catch (Exception e) {
            log.error("EMAIL Brevo failed to={} subject={}: {}", to, subject, e.getMessage());
            return false;
        }
    }

    private boolean sendViaSmtp(String to, String subject, String textBody) {
        try {
            var message = javaMailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(mailProperties.getFrom(), SENDER_NAME);
            helper.setReplyTo(replyToAddress(), SENDER_NAME);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(textBody, toHtml(textBody));
            javaMailSender.send(message);
            log.info("EMAIL SMTP sent to={} subject={}", to, subject);
            return true;
        } catch (Exception e) {
            log.error("EMAIL SMTP failed to={} subject={}: {}", to, subject, e.getMessage());
            return false;
        }
    }

    String replyToAddress() {
        String configured = mailProperties.getReplyTo();
        if (configured != null && !configured.isBlank()) {
            return configured.trim();
        }
        String from = mailProperties.getFrom();
        if (from != null && from.regionMatches(true, 0, "noreply@", 0, 8) && from.indexOf('@') > 0) {
            return "contact@" + from.substring(from.indexOf('@') + 1);
        }
        return from;
    }

    static String toHtml(String textBody) {
        String source = textBody == null ? "" : textBody;
        Matcher matcher = URL.matcher(source);
        StringBuilder linked = new StringBuilder();
        String firstUrl = null;
        int last = 0;
        while (matcher.find()) {
            linked.append(escapeHtml(source.substring(last, matcher.start())));
            String raw = matcher.group();
            String url = trimUrl(raw);
            if (firstUrl == null) {
                firstUrl = url;
            }
            String safeUrl = escapeHtml(url);
            linked.append("<a href=\"")
                    .append(safeUrl)
                    .append("\" style=\"color:#2d6133;font-weight:700;text-decoration:underline\">")
                    .append(safeUrl)
                    .append("</a>");
            linked.append(escapeHtml(raw.substring(url.length())));
            last = matcher.end();
        }
        linked.append(escapeHtml(source.substring(last)));
        String htmlBody = linked.toString().replace("\n", "<br>\n");
        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html><html lang=\"fr\"><head><meta charset=\"UTF-8\">");
        html.append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">");
        html.append("<title>Bark &amp; Walk</title></head>");
        html.append("<body style=\"margin:0;padding:0;background:#ddebd6;\">");
        html.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" ");
        html.append("style=\"background:#ddebd6;margin:0;padding:0\">");
        html.append("<tr><td align=\"center\" style=\"padding:28px 12px\">");
        html.append("<table role=\"presentation\" width=\"600\" cellpadding=\"0\" cellspacing=\"0\" ");
        html.append("style=\"max-width:600px;width:100%;background:#ffffff;border-radius:18px;");
        html.append("overflow:hidden;border:1px solid #d5ddd3\">");
        html.append("<tr><td style=\"background:#2d6133;padding:22px 28px\">");
        html.append("<p style=\"margin:0;font-family:Nunito,Arial,sans-serif;font-size:12px;");
        html.append("letter-spacing:0.16em;color:#f7f1e3;font-weight:800\">BARK &amp; WALK</p>");
        html.append("<p style=\"margin:8px 0 0;font-family:Nunito,Arial,sans-serif;font-size:22px;");
        html.append("line-height:1.3;color:#ffffff;font-weight:800\">Promenades de chiens, en confiance</p>");
        html.append("</td></tr>");
        html.append("<tr><td style=\"height:6px;background:#f28a1e;font-size:0;line-height:0\">&nbsp;</td></tr>");
        html.append("<tr><td style=\"padding:28px;font-family:'DM Sans',Arial,sans-serif;");
        html.append("color:#182018;font-size:16px;line-height:1.65\">");
        html.append(htmlBody);
        if (firstUrl != null) {
            String safeUrl = escapeHtml(firstUrl);
            html.append("<p style=\"margin:24px 0 8px\"><a href=\"").append(safeUrl).append("\" ");
            html.append("style=\"display:inline-block;background:#f28a1e;color:#1c3a22;");
            html.append("text-decoration:none;padding:12px 20px;border-radius:999px;");
            html.append("font-family:Nunito,Arial,sans-serif;font-weight:800;font-size:15px\">");
            html.append("Ouvrir le lien</a></p>");
        }
        html.append("</td></tr>");
        html.append("<tr><td style=\"padding:18px 28px 24px;background:#f7f1e3;");
        html.append("font-family:Arial,sans-serif;font-size:13px;line-height:1.5;color:#667066\">");
        html.append("Bark &amp; Walk — <a href=\"https://barkwalk.fr\" style=\"color:#2d6133;");
        html.append("font-weight:700;text-decoration:none\">https://barkwalk.fr</a><br>");
        html.append("Pour nous écrire : <a href=\"mailto:contact@barkwalk.fr\" style=\"color:#2d6133\">");
        html.append("contact@barkwalk.fr</a>");
        html.append("</td></tr></table></td></tr></table></body></html>");
        return html.toString();
    }

    static String trimUrl(String url) {
        int end = url.length();
        while (end > 0) {
            char last = url.charAt(end - 1);
            if (last == '.' || last == ',' || last == ';' || last == ')' || last == ']' || last == '>') {
                end--;
            } else {
                break;
            }
        }
        return url.substring(0, end);
    }

    private static String escapeHtml(String value) {
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
