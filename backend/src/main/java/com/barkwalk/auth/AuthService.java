package com.barkwalk.auth;

import com.barkwalk.auth.domain.AuthTokenType;
import com.barkwalk.auth.dto.AuthDtos.LoginRequest;
import com.barkwalk.auth.dto.AuthDtos.RegisterRequest;
import com.barkwalk.auth.dto.AuthDtos.RegisterResponse;
import com.barkwalk.auth.dto.AuthDtos.TokenResponse;
import com.barkwalk.auth.jwt.JwtService;
import com.barkwalk.auth.ratelimit.RecipientEmailRateLimiter;
import com.barkwalk.auth.ratelimit.RecipientEmailRateLimiter.Kind;
import com.barkwalk.common.Role;
import com.barkwalk.user.domain.Profile;
import com.barkwalk.user.domain.RefreshToken;
import com.barkwalk.user.domain.User;
import com.barkwalk.user.repository.ProfileRepository;
import com.barkwalk.user.repository.RefreshTokenRepository;
import com.barkwalk.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

// Inscription, connexion, refresh et déconnexion. Les jetons bruts ne sont jamais persistés, seulement
// leur empreinte.
@Service
public class AuthService {
    private static final int MAX_PASSWORD_BYTES = 72;

    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final LegalProperties legalProperties;
    private final AuthTokenService authTokenService;
    private final LoginLockoutService loginLockoutService;
    private final RecipientEmailRateLimiter recipientEmailRateLimiter;

    public AuthService(
            UserRepository userRepository,
            ProfileRepository profileRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            AuthenticationManager authenticationManager,
            LegalProperties legalProperties,
            AuthTokenService authTokenService,
            LoginLockoutService loginLockoutService,
            RecipientEmailRateLimiter recipientEmailRateLimiter) {
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.authenticationManager = authenticationManager;
        this.legalProperties = legalProperties;
        this.authTokenService = authTokenService;
        this.loginLockoutService = loginLockoutService;
        this.recipientEmailRateLimiter = recipientEmailRateLimiter;
    }

    // Crée le compte et le profil associé. L'e-mail est normalisé avant stockage.
    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        if (!request.acceptTerms()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Terms must be accepted");
        }
        assertPasswordBytes(request.password());
        Optional<User> existing = userRepository.findByEmailIgnoreCase(request.email().trim());
        if (existing.isPresent()) {
            passwordEncoder.encode(request.password());
            if (recipientEmailRateLimiter.tryAcquire(request.email(), Kind.EXISTING_ACCOUNT)) {
                authTokenService.sendExistingAccountNotice(existing.get());
            }
            return RegisterResponse.neutral();
        }
        User user = new User();
        user.setEmail(request.email().trim().toLowerCase());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setEmailVerified(false);
        user.setEnabled(true);
        user.setRoles(Set.of(Role.USER));
        user.setTermsAcceptedAt(Instant.now());
        user.setTermsVersion(legalProperties.getTermsVersion());
        user.setLastLoginAt(Instant.now());
        user = userRepository.save(user);

        Profile profile = new Profile();
        profile.setUserId(user.getId());
        profile.setFirstName(request.firstName());
        profile.setLastName(request.lastName());
        profile.setCityId(request.cityId());
        profile.setCommunityOrgStatus("NONE");
        profile.setReviewStatus("VALIDATED");
        profileRepository.save(profile);
        authTokenService.sendEmailVerification(user);
        return RegisterResponse.neutral();
    }

    @Transactional
    public TokenResponse login(LoginRequest request) {
        return login(request, "unknown");
    }

    @Transactional
    public TokenResponse login(LoginRequest request, String clientIp) {
        String email = request.email().trim().toLowerCase();
        String ip = clientIp == null || clientIp.isBlank() ? "unknown" : clientIp;
        if (loginLockoutService.isPairLocked(email, ip)) {
            throw invalidCredentials();
        }
        User user = userRepository.findByEmailIgnoreCase(email).orElse(null);
        if (user != null
                && user.getLockedUntil() != null
                && user.getLockedUntil().isAfter(Instant.now())) {
            throw invalidCredentials();
        }
        try {
            authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(email, request.password()));
        } catch (Exception ex) {
            loginLockoutService.recordFailure(email, ip, user == null ? null : user.getId());
            throw invalidCredentials();
        }
        User ok = userRepository.findByEmailIgnoreCase(email).orElseThrow(this::invalidCredentials);
        ok.setFailedLoginAttempts(0);
        ok.setLastLoginAt(Instant.now());
        ok.setUpdatedAt(Instant.now());
        userRepository.save(ok);
        loginLockoutService.recordSuccess(email, ip);
        return issueTokens(ok);
    }

    private ResponseStatusException invalidCredentials() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Identifiants invalides");
    }

    // Rotation avec famille : réutilisation d'un refresh révoqué → révocation de toute la famille.
    @Transactional
    public TokenResponse refresh(String refreshTokenRaw) {
        String hash = sha256(refreshTokenRaw);
        Optional<RefreshToken> maybe = refreshTokenRepository.findByTokenHash(hash);
        if (maybe.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid refresh token");
        }
        RefreshToken stored = maybe.get();
        if (stored.isRevoked()) {
            stored.setReusedAt(Instant.now());
            refreshTokenRepository.save(stored);
            for (RefreshToken sibling : refreshTokenRepository.findByFamilyId(stored.getFamilyId())) {
                sibling.setRevoked(true);
                refreshTokenRepository.save(sibling);
            }
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token reuse detected");
        }
        if (stored.getExpiresAt().isBefore(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token expired");
        }
        User user = userRepository.findById(stored.getUserId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User missing"));
        if (!user.isEnabled()
                || user.isDeleted()
                || (user.getLockedUntil() != null && user.getLockedUntil().isAfter(Instant.now()))) {
            for (RefreshToken sibling : refreshTokenRepository.findByFamilyId(stored.getFamilyId())) {
                sibling.setRevoked(true);
                refreshTokenRepository.save(sibling);
            }
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid refresh token");
        }
        stored.setRevoked(true);
        refreshTokenRepository.save(stored);
        TokenResponse tokens = issueTokens(user, stored.getFamilyId());
        refreshTokenRepository.findByTokenHash(sha256(tokens.refreshToken())).ifPresent(created -> {
            stored.setReplacedByTokenId(created.getId());
            refreshTokenRepository.save(stored);
        });
        return tokens;
    }

    @Transactional
    public void logout(String refreshTokenRaw) {
        refreshTokenRepository.findByTokenHashAndRevokedFalse(sha256(refreshTokenRaw))
                .ifPresent(t -> t.setRevoked(true));
    }

    @Transactional
    public void requestMagicLink(String email) {
        if (email == null || email.isBlank()) {
            return;
        }
        userRepository.findByEmailIgnoreCase(email.trim().toLowerCase()).ifPresent(user -> {
            if (user.isEnabled() && !user.isDeleted()) {
                authTokenService.sendMagicLogin(user);
            }
        });
    }

    @Transactional
    public void verifyEmail(String rawToken) {
        User user = authTokenService.consume(rawToken, AuthTokenType.EMAIL_VERIFY);
        user.setEmailVerified(true);
        user.setUpdatedAt(Instant.now());
        userRepository.save(user);
    }

    @Transactional
    public void resendVerification(String email) {
        if (email == null || email.isBlank()) {
            return;
        }
        userRepository.findByEmailIgnoreCase(email.trim().toLowerCase()).ifPresent(user -> {
            if (!user.isEmailVerified() && user.isEnabled() && !user.isDeleted()) {
                if (recipientEmailRateLimiter.tryAcquire(email, Kind.RESEND_VERIFICATION)) {
                    authTokenService.sendEmailVerification(user);
                }
            }
        });
    }

    @Transactional
    public void forgotPassword(String email) {
        if (email == null || email.isBlank()) {
            return;
        }
        userRepository.findByEmailIgnoreCase(email.trim().toLowerCase()).ifPresent(user -> {
            if (user.isEnabled() && !user.isDeleted() && user.getPasswordHash() != null) {
                if (recipientEmailRateLimiter.tryAcquire(email, Kind.FORGOT_PASSWORD)) {
                    authTokenService.sendPasswordReset(user);
                }
            }
        });
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        assertPasswordBytes(newPassword);
        User user = authTokenService.consume(rawToken, AuthTokenType.PASSWORD_RESET);
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        user.setUpdatedAt(Instant.now());
        userRepository.save(user);
        loginLockoutService.clearEmail(user.getEmail());
        revokeAllRefreshTokens(user.getId());
    }

    @Transactional
    public TokenResponse magicLogin(String rawToken) {
        User user = authTokenService.consume(rawToken, AuthTokenType.MAGIC_LOGIN);
        if (!user.isEnabled() || user.isDeleted()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }
        user.setEmailVerified(true);
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        user.setLastLoginAt(Instant.now());
        user.setUpdatedAt(Instant.now());
        userRepository.save(user);
        return issueTokens(user);
    }

    private void revokeAllRefreshTokens(Long userId) {
        List<RefreshToken> tokens = refreshTokenRepository.findByUserIdAndRevokedFalse(userId);
        for (RefreshToken token : tokens) {
            token.setRevoked(true);
            refreshTokenRepository.save(token);
        }
    }

    private static void assertPasswordBytes(String password) {
        if (password == null || password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mot de passe trop long");
        }
    }

    @Transactional
    public TokenResponse issueSession(User user) {
        return issueTokens(user);
    }

    public void assertPasswordPolicy(String password) {
        assertPasswordBytes(password);
    }

    // Seule l'empreinte SHA-256 du refresh est enregistrée ; le client reçoit la valeur brute une fois.
    private TokenResponse issueTokens(User user) {
        return issueTokens(user, UUID.randomUUID());
    }

    private TokenResponse issueTokens(User user, UUID familyId) {
        String access = jwtService.createAccessToken(user.getId(), user.getEmail(), user.getRoles());
        String refreshRaw = UUID.randomUUID() + "." + UUID.randomUUID();
        RefreshToken refresh = new RefreshToken();
        refresh.setUserId(user.getId());
        refresh.setTokenHash(sha256(refreshRaw));
        refresh.setFamilyId(familyId != null ? familyId : UUID.randomUUID());
        refresh.setExpiresAt(Instant.now().plusSeconds(jwtService.getRefreshTokenDays() * 86400));
        refreshTokenRepository.save(refresh);
        Set<String> roles = user.getRoles().stream().map(Enum::name).collect(Collectors.toSet());
        return new TokenResponse(access, refreshRaw, "Bearer", 15, roles);
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
