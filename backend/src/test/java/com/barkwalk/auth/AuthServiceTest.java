package com.barkwalk.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final String PASSWORD = "Secret12chars!";

    @Mock
    private UserRepository userRepository;
    @Mock
    private ProfileRepository profileRepository;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtService jwtService;
    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private LegalProperties legalProperties;
    @Mock
    private AuthTokenService authTokenService;
    @Mock
    private LoginLockoutService loginLockoutService;
    @Mock
    private RecipientEmailRateLimiter recipientEmailRateLimiter;

    @InjectMocks
    private AuthService authService;

    @BeforeEach
    void allowRecipientEmails() {
        lenient().when(recipientEmailRateLimiter.tryAcquire(any(), any())).thenReturn(true);
    }

    private void stubTokenIssue() {
        when(jwtService.getRefreshTokenDays()).thenReturn(14L);
        when(jwtService.createAccessToken(any(), anyString(), any())).thenReturn("access.jwt");
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    // Refuse l'enregistrement sans acceptation des CGU.
    @Test
    void register_rejectsWhenCguNotAccepted() {
        var req = new RegisterRequest("Ada@Example.com", PASSWORD, "Ada", "Lovelace", 1L, false);
        assertThatThrownBy(() -> authService.register(req))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    // Normalise l'email et crée le profil utilisateur.
    @Test
    void register_normalizesEmailAndCreatesProfile() {
        when(passwordEncoder.encode(anyString())).thenReturn("hashed");
        when(userRepository.findByEmailIgnoreCase("Ada@Example.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            try {
                var f = User.class.getDeclaredField("id");
                f.setAccessible(true);
                f.set(u, 42L);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return u;
        });
        when(profileRepository.save(any(Profile.class))).thenAnswer(inv -> inv.getArgument(0));

        when(legalProperties.getTermsVersion()).thenReturn("2026-12");

        RegisterResponse response =
                authService.register(new RegisterRequest("Ada@Example.com", PASSWORD, "Ada", "Lovelace", 1L, true));

        assertThat(response.message()).isEqualTo("Vérifiez votre boîte mail");
        ArgumentCaptor<User> userCap = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCap.capture());
        assertThat(userCap.getValue().getEmail()).isEqualTo("ada@example.com");
        verify(profileRepository).save(any(Profile.class));
        verify(authTokenService).sendEmailVerification(any(User.class));
    }

    // Enregistre l'horodatage et la version des CGU acceptées.
    @Test
    void register_storesTermsAcceptanceTimestampAndVersion() {
        when(legalProperties.getTermsVersion()).thenReturn("2026-12");
        when(passwordEncoder.encode(anyString())).thenReturn("hashed");
        when(userRepository.findByEmailIgnoreCase("pat@example.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            try {
                var f = User.class.getDeclaredField("id");
                f.setAccessible(true);
                f.set(u, 7L);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return u;
        });
        when(profileRepository.save(any(Profile.class))).thenAnswer(inv -> inv.getArgument(0));

        Instant before = Instant.now();
        authService.register(new RegisterRequest("pat@example.com", PASSWORD, "Pat", "Martin", 1L, true));
        Instant after = Instant.now();

        ArgumentCaptor<User> userCap = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCap.capture());
        assertThat(userCap.getValue().getTermsAcceptedAt()).isBetween(before, after);
        assertThat(userCap.getValue().getTermsVersion()).isEqualTo("2026-12");
    }

    @Test
    void register_existingEmailReturnsNeutralBodyAndSendsNotice() {
        User existing = user(3L, "ada@example.com", Set.of(Role.USER));
        when(userRepository.findByEmailIgnoreCase("ada@example.com")).thenReturn(Optional.of(existing));

        RegisterResponse response =
                authService.register(new RegisterRequest("ada@example.com", PASSWORD, "Ada", "Lovelace", 1L, true));

        assertThat(response.message()).isEqualTo("Vérifiez votre boîte mail");
        verify(authTokenService).sendExistingAccountNotice(existing);
        verify(userRepository, never()).save(any());
        verify(authTokenService, never()).sendEmailVerification(any());
        verify(passwordEncoder).encode(PASSWORD);
    }

    @Test
    void register_existingEmailEncodesPasswordToAlignTiming() {
        User existing = user(3L, "ada@example.com", Set.of(Role.USER));
        when(userRepository.findByEmailIgnoreCase("ada@example.com")).thenReturn(Optional.of(existing));

        authService.register(new RegisterRequest("ada@example.com", PASSWORD, "Ada", "Lovelace", 1L, true));

        verify(passwordEncoder).encode(PASSWORD);
    }

    // Retourne les jetons après authentification.
    @Test
    void login_returnsTokens() {
        stubTokenIssue();
        User user = user(7L, "user@example.com", Set.of(Role.USER));
        when(userRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(Optional.of(user));

        TokenResponse tokens = authService.login(new LoginRequest("user@example.com", PASSWORD));
        assertThat(tokens.tokenType()).isEqualTo("Bearer");
        verify(authenticationManager).authenticate(any());
    }

    @Test
    void login_lockedAccountReturnsInvalidCredentials() {
        User user = user(7L, "user@example.com", Set.of(Role.USER));
        user.setLockedUntil(Instant.now().plus(10, ChronoUnit.MINUTES));
        when(userRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.login(new LoginRequest("user@example.com", PASSWORD), "10.0.0.1"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(rse.getReason()).isEqualTo("Identifiants invalides");
                });
        verify(authenticationManager, never()).authenticate(any());
    }

    @Test
    void login_failedAuth_recordsPairFailure() {
        User user = user(7L, "user@example.com", Set.of(Role.USER));
        when(userRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(Optional.of(user));
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("bad"));

        assertThatThrownBy(() -> authService.login(new LoginRequest("user@example.com", "WrongPassword12"), "10.0.0.1"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        verify(loginLockoutService).recordFailure("user@example.com", "10.0.0.1", 7L);
        verify(userRepository, never()).save(any());
    }

    @Test
    void login_lockedPairReturnsInvalidCredentials() {
        when(loginLockoutService.isPairLocked("user@example.com", "10.0.0.1")).thenReturn(true);

        assertThatThrownBy(() -> authService.login(new LoginRequest("user@example.com", PASSWORD), "10.0.0.1"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(rse.getReason()).isEqualTo("Identifiants invalides");
                });
        verify(authenticationManager, never()).authenticate(any());
    }

    // Refuse un refresh inconnu.
    @Test
    void refresh_rejectsUnknownToken() {
        when(refreshTokenRepository.findByTokenHash(anyString())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> authService.refresh("raw-token"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    // Révoque toute la famille si un refresh déjà révoqué est réutilisé.
    @Test
    void refresh_revokedTokenRevokesFamily() {
        java.util.UUID family = java.util.UUID.randomUUID();
        RefreshToken stored = new RefreshToken();
        stored.setUserId(7L);
        stored.setFamilyId(family);
        stored.setRevoked(true);
        stored.setExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS));
        RefreshToken sibling = new RefreshToken();
        sibling.setFamilyId(family);
        sibling.setRevoked(false);
        when(refreshTokenRepository.findByTokenHash(anyString())).thenReturn(Optional.of(stored));
        when(refreshTokenRepository.findByFamilyId(family)).thenReturn(java.util.List.of(stored, sibling));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> authService.refresh("raw-token"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(rse.getReason()).contains("reuse");
                });
        assertThat(stored.getReusedAt()).isNotNull();
        assertThat(sibling.isRevoked()).isTrue();
        verify(refreshTokenRepository, times(3)).save(any(RefreshToken.class));
    }

    // Refuse de rafraîchir un jeton expiré.
    @Test
    void refresh_rejectsExpiredToken() {
        RefreshToken stored = new RefreshToken();
        stored.setUserId(1L);
        stored.setTokenHash("abc");
        stored.setExpiresAt(Instant.now().minus(1, ChronoUnit.HOURS));
        when(refreshTokenRepository.findByTokenHash(anyString())).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> authService.refresh("raw-token"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    // Renouvelle et fait pivoter un jeton valide.
    @Test
    void refresh_rotatesValidToken() {
        stubTokenIssue();
        RefreshToken stored = new RefreshToken();
        stored.setUserId(7L);
        stored.setFamilyId(java.util.UUID.randomUUID());
        stored.setExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS));
        when(refreshTokenRepository.findByTokenHash(anyString())).thenReturn(Optional.of(stored));
        when(userRepository.findById(7L)).thenReturn(Optional.of(user(7L, "user@example.com", Set.of(Role.USER))));

        TokenResponse tokens = authService.refresh("raw-token");
        assertThat(stored.isRevoked()).isTrue();
        assertThat(tokens.accessToken()).isEqualTo("access.jwt");
    }

    @Test
    void refresh_rejectsDisabledAccountAndRevokesFamily() {
        java.util.UUID family = java.util.UUID.randomUUID();
        RefreshToken stored = new RefreshToken();
        stored.setUserId(7L);
        stored.setFamilyId(family);
        stored.setExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS));
        User disabled = user(7L, "user@example.com", Set.of(Role.USER));
        disabled.setEnabled(false);
        when(refreshTokenRepository.findByTokenHash(anyString())).thenReturn(Optional.of(stored));
        when(userRepository.findById(7L)).thenReturn(Optional.of(disabled));
        when(refreshTokenRepository.findByFamilyId(family)).thenReturn(java.util.List.of(stored));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> authService.refresh("raw-token"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(stored.isRevoked()).isTrue();
    }

    // Révoque le jeton lors de la déconnexion.
    @Test
    void logout_revokesWhenPresent() {
        RefreshToken stored = new RefreshToken();
        when(refreshTokenRepository.findByTokenHashAndRevokedFalse(anyString())).thenReturn(Optional.of(stored));
        authService.logout("raw");
        assertThat(stored.isRevoked()).isTrue();
    }

    // Magic-link : n'envoie rien si l'e-mail est inconnu.
    @Test
    void magicLink_doesNotThrowWhenUnknownEmail() {
        when(userRepository.findByEmailIgnoreCase("ghost@example.com")).thenReturn(Optional.empty());
        authService.requestMagicLink("ghost@example.com");
        authService.requestMagicLink(" ");
        authService.requestMagicLink(null);
        verify(authTokenService, never()).sendMagicLogin(any());
    }

    @Test
    void requestMagicLink_sendsWhenUserEnabled() {
        User user = user(7L, "user@example.com", Set.of(Role.USER));
        when(userRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(Optional.of(user));
        authService.requestMagicLink("User@Example.com");
        verify(authTokenService).sendMagicLogin(user);
    }

    @Test
    void resendVerification_sendsWhenUnverified() {
        User user = user(7L, "user@example.com", Set.of(Role.USER));
        user.setEmailVerified(false);
        when(userRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(Optional.of(user));
        authService.resendVerification("user@example.com");
        authService.resendVerification(" ");
        verify(authTokenService).sendEmailVerification(user);
    }

    @Test
    void forgotPassword_skipsSendWhenRecipientLimitReached() {
        User user = user(7L, "user@example.com", Set.of(Role.USER));
        user.setPasswordHash("hashed");
        when(userRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(Optional.of(user));
        when(recipientEmailRateLimiter.tryAcquire("user@example.com", Kind.FORGOT_PASSWORD)).thenReturn(false);

        authService.forgotPassword("user@example.com");

        verify(authTokenService, never()).sendPasswordReset(any());
    }

    @Test
    void verifyEmail_marksVerified() {
        User user = user(7L, "user@example.com", Set.of(Role.USER));
        when(authTokenService.consume("raw-verify", AuthTokenType.EMAIL_VERIFY)).thenReturn(user);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        authService.verifyEmail("raw-verify");
        assertThat(user.isEmailVerified()).isTrue();
    }

    @Test
    void magicLogin_issuesTokens() {
        stubTokenIssue();
        User user = user(7L, "user@example.com", Set.of(Role.USER));
        when(authTokenService.consume("raw-magic", AuthTokenType.MAGIC_LOGIN)).thenReturn(user);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        TokenResponse tokens = authService.magicLogin("raw-magic");
        assertThat(tokens.accessToken()).isEqualTo("access.jwt");
        assertThat(user.isEmailVerified()).isTrue();
    }

    @Test
    void magicLogin_rejectsDisabledUser() {
        User user = user(7L, "user@example.com", Set.of(Role.USER));
        user.setEnabled(false);
        when(authTokenService.consume("raw-magic", AuthTokenType.MAGIC_LOGIN)).thenReturn(user);
        assertThatThrownBy(() -> authService.magicLogin("raw-magic"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void register_rejectsPasswordOverBcryptLimit() {
        String tooLong = "a".repeat(73);
        assertThatThrownBy(() -> authService.register(
                        new RegisterRequest("ada@example.com", tooLong, "Ada", "Lovelace", 1L, true)))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void resetPassword_revokesRefreshTokensAndUnlocks() {
        User user = user(7L, "user@example.com", Set.of(Role.USER));
        user.setLockedUntil(Instant.now().plus(10, ChronoUnit.MINUTES));
        user.setFailedLoginAttempts(3);
        RefreshToken refresh = new RefreshToken();
        refresh.setRevoked(false);
        when(authTokenService.consume("raw-reset", AuthTokenType.PASSWORD_RESET)).thenReturn(user);
        when(passwordEncoder.encode(PASSWORD)).thenReturn("new-hash");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(refreshTokenRepository.findByUserIdAndRevokedFalse(7L)).thenReturn(List.of(refresh));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        authService.resetPassword("raw-reset", PASSWORD);

        assertThat(user.getPasswordHash()).isEqualTo("new-hash");
        assertThat(user.getLockedUntil()).isNull();
        assertThat(user.getFailedLoginAttempts()).isZero();
        assertThat(refresh.isRevoked()).isTrue();
        verify(loginLockoutService).clearEmail("user@example.com");
    }

    private static User user(long id, String email, Set<Role> roles) {
        User u = new User();
        try {
            var f = User.class.getDeclaredField("id");
            f.setAccessible(true);
            f.set(u, id);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        u.setEmail(email);
        u.setRoles(roles);
        u.setEnabled(true);
        return u;
    }
}
