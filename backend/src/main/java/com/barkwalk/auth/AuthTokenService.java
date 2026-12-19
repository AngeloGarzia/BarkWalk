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
                "Vérifiez votre adresse e-mail Bark & Walk",
                "Bonjour,\n\nConfirmez votre adresse en ouvrant ce lien (valable 24 h) :\n"
                        + link
                        + "\n\nSi vous n'êtes pas à l'origine de cette demande, ignorez ce message.\n");
    }

    public void sendExistingAccountNotice(User user) {
        emailSender.send(
                user.getEmail(),
                "Vous avez déjà un compte Bark & Walk",
                "Bonjour,\n\nUn essai d'inscription a été fait avec cette adresse. Vous avez déjà un compte.\n"
                        + "Connectez-vous ou réinitialisez votre mot de passe si besoin.\n\n"
                        + "Si vous n'êtes pas à l'origine de cette demande, ignorez ce message.\n");
    }

    @Transactional
    public void sendPasswordReset(User user) {
        String raw = issue(user.getId(), AuthTokenType.PASSWORD_RESET, PASSWORD_RESET_TTL);
        String link = publicLink("/auth/reset", raw);
        emailSender.send(
                user.getEmail(),
                "Réinitialisation de votre mot de passe Bark & Walk",
                "Bonjour,\n\nPour choisir un nouveau mot de passe, ouvrez ce lien (valable 1 h) :\n"
                        + link
                        + "\n\nSi vous n'êtes pas à l'origine de cette demande, ignorez ce message.\n");
    }

    @Transactional
    public void sendMagicLogin(User user) {
        String raw = issue(user.getId(), AuthTokenType.MAGIC_LOGIN, MAGIC_LOGIN_TTL);
        String link = publicLink("/auth/magic", raw);
        emailSender.send(
                user.getEmail(),
                "Votre lien de connexion Bark & Walk",
                "Bonjour,\n\nConnectez-vous en ouvrant ce lien (valable 15 min, usage unique) :\n"
                        + link
                        + "\n\nSi vous n'êtes pas à l'origine de cette demande, ignorez ce message.\n");
    }

    @Transactional
    public User consume(String rawToken, AuthTokenType expectedType) {
        if (rawToken == null || rawToken.isBlank()) {
            throw invalidToken();
        }
        AuthToken stored = authTokenRepository.findByTokenHash(sha256(rawToken.trim())).orElseThrow(this::invalidToken);
        if (stored.getType() != expectedType
                || stored.getUsedAt() != null
                || stored.getExpiresAt().isBefore(Instant.now())) {
            throw invalidToken();
        }
        stored.setUsedAt(Instant.now());
        authTokenRepository.save(stored);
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
