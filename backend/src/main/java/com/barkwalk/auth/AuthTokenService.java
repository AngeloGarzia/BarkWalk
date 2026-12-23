package com.barkwalk.auth;

import com.barkwalk.auth.domain.AuthToken;
import com.barkwalk.auth.domain.AuthTokenType;
import com.barkwalk.auth.repository.AuthTokenRepository;
import com.barkwalk.common.EmailSender;
import com.barkwalk.user.domain.User;
import com.barkwalk.user.repository.UserRepository;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

// Émission et consommation de jetons à usage unique. Seul le hash SHA-256 est stocké.
@Service
public class AuthTokenService {
    private static final Duration EMAIL_VERIFY_TTL = Duration.ofHours(24);
    private static final Duration PASSWORD_RESET_TTL = Duration.ofHours(1);
    private static final Duration MAGIC_LOGIN_TTL = Duration.ofMinutes(15);
    static final Duration INVITATION_TTL = Duration.ofDays(7);
    static final Duration ADMIN_LOGIN_INVITE_TTL = Duration.ofHours(24);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AuthTokenRepository authTokenRepository;
    private final UserRepository userRepository;
    private final EmailSender emailSender;
    private final AppPublicUrlProperties appPublicUrlProperties;

    public AuthTokenService(
            AuthTokenRepository authTokenRepository,
            UserRepository userRepository,
            EmailSender emailSender,
            AppPublicUrlProperties appPublicUrlProperties) {
        this.authTokenRepository = authTokenRepository;
        this.userRepository = userRepository;
        this.emailSender = emailSender;
        this.appPublicUrlProperties = appPublicUrlProperties;
    }

    @Transactional
    public void sendEmailVerification(User user) {
        String raw = issue(user.getId(), AuthTokenType.EMAIL_VERIFY, EMAIL_VERIFY_TTL);
        String link = publicLink("/auth/verify", raw);
        emailSender.send(
                user.getEmail(),
                "Confirmez votre adresse e-mail — Bark & Walk",
                "Bonjour,\n\n"
                        + "Nous vous remercions de votre inscription sur Bark & Walk.\n\n"
                        + "Pour confirmer votre adresse e-mail, veuillez ouvrir le lien ci-dessous. "
                        + "Il reste valable 24 heures.\n"
                        + link
                        + "\n\nSi vous n'êtes pas à l'origine de cette demande, vous pouvez ignorer ce message.\n\n"
                        + closing());
    }

    public void sendExistingAccountNotice(User user) {
        emailSender.send(
                user.getEmail(),
                "Vous disposez déjà d'un compte Bark & Walk",
                "Bonjour,\n\n"
                        + "Une tentative d'inscription a été effectuée avec cette adresse e-mail. "
                        + "Un compte Bark & Walk existe déjà.\n\n"
                        + "Vous pouvez vous connecter, ou réinitialiser votre mot de passe si vous en avez besoin.\n\n"
                        + "Si vous n'êtes pas à l'origine de cette demande, vous pouvez ignorer ce message.\n\n"
                        + closing());
    }

    @Transactional
    public void sendPasswordReset(User user) {
        String raw = issue(user.getId(), AuthTokenType.PASSWORD_RESET, PASSWORD_RESET_TTL);
        String link = publicLink("/auth/reset", raw);
        emailSender.send(
                user.getEmail(),
                "Réinitialisation de votre mot de passe — Bark & Walk",
                "Bonjour,\n\n"
                        + "Vous avez demandé à choisir un nouveau mot de passe. "
                        + "Veuillez ouvrir le lien ci-dessous. Il reste valable 1 heure.\n"
                        + link
                        + "\n\nSi vous n'êtes pas à l'origine de cette demande, vous pouvez ignorer ce message. "
                        + "Votre mot de passe actuel restera inchangé.\n\n"
                        + closing());
    }

    @Transactional
    public void sendMagicLogin(User user) {
        String raw = issue(user.getId(), AuthTokenType.MAGIC_LOGIN, MAGIC_LOGIN_TTL);
        String link = publicLink("/auth/magic", raw);
        emailSender.send(
                user.getEmail(),
                "Votre lien de connexion — Bark & Walk",
                "Bonjour,\n\n"
                        + "Pour vous connecter à votre espace Bark & Walk, veuillez ouvrir le lien ci-dessous. "
                        + "Il reste valable 15 minutes et ne peut être utilisé qu'une seule fois.\n"
                        + link
                        + "\n\nSi vous n'êtes pas à l'origine de cette demande, vous pouvez ignorer ce message.\n\n"
                        + closing());
    }

    @Transactional
    public void sendAdminLoginInvite(User user) {
        String raw = issue(user.getId(), AuthTokenType.MAGIC_LOGIN, ADMIN_LOGIN_INVITE_TTL);
        String link = publicLink("/auth/magic", raw);
        emailSender.sendRequired(
                user.getEmail(),
                "Invitation à vous connecter — Bark & Walk",
                "Bonjour,\n\n"
                        + "Un administrateur vous invite à vous connecter à Bark & Walk. "
                        + "Veuillez ouvrir le lien ci-dessous. Il reste valable 24 heures et ne peut être utilisé qu'une seule fois.\n"
                        + link
                        + "\n\nSi vous n'attendiez pas cette invitation, vous pouvez ignorer ce message.\n\n"
                        + closing());
    }

    public void sendAccountInvitation(String email, String rawToken, String firstName) {
        String link = publicLink("/auth/invite", rawToken);
        String hello = firstName == null || firstName.isBlank() ? "Bonjour," : "Bonjour " + firstName.trim() + ",";
        emailSender.sendRequired(
                email,
                "Invitation à créer votre compte — Bark & Walk",
                hello
                        + "\n\nUn administrateur vous invite à créer votre compte Bark & Walk. "
                        + "Veuillez ouvrir le lien ci-dessous. Il reste valable 7 jours.\n"
                        + link
                        + "\n\nVous choisirez ensuite votre mot de passe, puis vous serez connecté.\n\n"
                        + "Si vous n'attendiez pas cette invitation, vous pouvez ignorer ce message.\n\n"
                        + closing());
    }

    private static String closing() {
        return "Nous vous remercions de votre confiance.\n\nBien cordialement,\nL'équipe Bark & Walk\n";
    }

    public String newRawToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    @Transactional
    public User consume(String rawToken, AuthTokenType expectedType) {
        if (rawToken == null || rawToken.isBlank()) {
            throw invalidToken();
        }
        String hash = sha256(rawToken.trim());
        Instant now = Instant.now();
        int updated = authTokenRepository.consumeIfValid(hash, expectedType, now);
        if (updated != 1) {
            throw invalidToken();
        }
        AuthToken stored = authTokenRepository.findByTokenHash(hash).orElseThrow(this::invalidToken);
        return userRepository.findById(stored.getUserId()).orElseThrow(this::invalidToken);
    }

    private String issue(Long userId, AuthTokenType type, Duration ttl) {
        Instant now = Instant.now();
        for (AuthToken previous : authTokenRepository.findByUserIdAndTypeAndUsedAtIsNull(userId, type)) {
            previous.setUsedAt(now);
            authTokenRepository.save(previous);
        }
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        AuthToken token = new AuthToken();
        token.setUserId(userId);
        token.setType(type);
        token.setTokenHash(sha256(raw));
        token.setExpiresAt(now.plus(ttl));
        authTokenRepository.save(token);
        return raw;
    }

    private String publicLink(String path, String rawToken) {
        String base = appPublicUrlProperties.getPublicUrl();
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + path + "?token=" + URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
    }

    private ResponseStatusException invalidToken() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Jeton invalide ou expiré");
    }

    static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
