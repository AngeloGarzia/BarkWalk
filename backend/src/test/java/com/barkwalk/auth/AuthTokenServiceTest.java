package com.barkwalk.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barkwalk.auth.domain.AuthToken;
import com.barkwalk.auth.domain.AuthTokenType;
import com.barkwalk.auth.repository.AuthTokenRepository;
import com.barkwalk.common.EmailSender;
import com.barkwalk.user.domain.User;
import com.barkwalk.user.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class AuthTokenServiceTest {

    @Mock
    private AuthTokenRepository authTokenRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private EmailSender emailSender;

    private AuthTokenService authTokenService;

    @BeforeEach
    void setUp() {
        AppPublicUrlProperties props = new AppPublicUrlProperties();
        props.setPublicUrl("http://localhost:4200");
        authTokenService = new AuthTokenService(authTokenRepository, userRepository, emailSender, props);
    }

    @Test
    void consume_rejectsExpiredToken() {
        when(authTokenRepository.consumeIfValid(
                        org.mockito.ArgumentMatchers.eq(AuthTokenService.sha256("raw")),
                        org.mockito.ArgumentMatchers.eq(AuthTokenType.EMAIL_VERIFY),
                        any()))
                .thenReturn(0);

        assertThatThrownBy(() -> authTokenService.consume("raw", AuthTokenType.EMAIL_VERIFY))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void consume_rejectsReusedToken() {
        when(authTokenRepository.consumeIfValid(
                        org.mockito.ArgumentMatchers.eq(AuthTokenService.sha256("raw")),
                        org.mockito.ArgumentMatchers.eq(AuthTokenType.EMAIL_VERIFY),
                        any()))
                .thenReturn(0);

        assertThatThrownBy(() -> authTokenService.consume("raw", AuthTokenType.EMAIL_VERIFY))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void consume_rejectsForgedToken() {
        when(authTokenRepository.consumeIfValid(any(), any(), any())).thenReturn(0);
        assertThatThrownBy(() -> authTokenService.consume("forged", AuthTokenType.PASSWORD_RESET))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void consume_loadsUserAfterAtomicUpdate() {
        String hash = AuthTokenService.sha256("raw");
        AuthToken stored = token(hash, AuthTokenType.EMAIL_VERIFY, Instant.now().plus(1, ChronoUnit.HOURS), Instant.now());
        User user = new User();
        setId(user, 1L);
        when(authTokenRepository.consumeIfValid(
                        org.mockito.ArgumentMatchers.eq(hash),
                        org.mockito.ArgumentMatchers.eq(AuthTokenType.EMAIL_VERIFY),
                        any()))
                .thenReturn(1);
        when(authTokenRepository.findByTokenHash(hash)).thenReturn(Optional.of(stored));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));

        assertThat(authTokenService.consume("raw", AuthTokenType.EMAIL_VERIFY)).isSameAs(user);
    }

    @Test
    void sendMagicLoginAndExistingAccountNotice() {
        User user = new User();
        setId(user, 4L);
        user.setEmail("ada@example.com");
        when(authTokenRepository.findByUserIdAndTypeAndUsedAtIsNull(org.mockito.ArgumentMatchers.eq(4L), any()))
                .thenReturn(List.of());
        when(authTokenRepository.save(any(AuthToken.class))).thenAnswer(inv -> inv.getArgument(0));

        authTokenService.sendMagicLogin(user);
        authTokenService.sendExistingAccountNotice(user);
        authTokenService.sendPasswordReset(user);

        verify(emailSender, org.mockito.Mockito.times(3))
                .send(org.mockito.ArgumentMatchers.eq("ada@example.com"), any(), any());
    }

    @Test
    void consume_rejectsBlankToken() {
        assertThatThrownBy(() -> authTokenService.consume(" ", AuthTokenType.EMAIL_VERIFY))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void issue_invalidatesPreviousUnusedTokens() {
        User user = new User();
        setId(user, 4L);
        user.setEmail("ada@example.com");
        AuthToken previous = token("old", AuthTokenType.EMAIL_VERIFY, Instant.now().plus(1, ChronoUnit.HOURS), null);
        when(authTokenRepository.findByUserIdAndTypeAndUsedAtIsNull(4L, AuthTokenType.EMAIL_VERIFY))
                .thenReturn(List.of(previous));
        when(authTokenRepository.save(any(AuthToken.class))).thenAnswer(inv -> inv.getArgument(0));

        authTokenService.sendEmailVerification(user);

        assertThat(previous.getUsedAt()).isNotNull();
    }

    // Le lien de connexion admin expire après 24 heures.
    @Test
    void sendAdminLoginInvite_expiresAfter24Hours() {
        User user = new User();
        setId(user, 4L);
        user.setEmail("ada@example.com");
        when(authTokenRepository.findByUserIdAndTypeAndUsedAtIsNull(4L, AuthTokenType.MAGIC_LOGIN))
                .thenReturn(List.of());
        when(authTokenRepository.save(any(AuthToken.class))).thenAnswer(inv -> inv.getArgument(0));

        Instant before = Instant.now();
        authTokenService.sendAdminLoginInvite(user);
        Instant after = Instant.now();

        ArgumentCaptor<AuthToken> cap = ArgumentCaptor.forClass(AuthToken.class);
        verify(authTokenRepository).save(cap.capture());
        Instant expiresAt = cap.getValue().getExpiresAt();
        assertThat(expiresAt).isAfterOrEqualTo(before.plus(AuthTokenService.ADMIN_LOGIN_INVITE_TTL));
        assertThat(expiresAt).isBeforeOrEqualTo(after.plus(AuthTokenService.ADMIN_LOGIN_INVITE_TTL));
        assertThat(Duration.between(before, expiresAt)).isLessThan(Duration.ofHours(25));
        verify(emailSender)
                .sendRequired(
                        org.mockito.ArgumentMatchers.eq("ada@example.com"),
                        any(),
                        org.mockito.ArgumentMatchers.contains("24 heures"));
    }

    @Test
    void sendEmailVerification_storesHashOnly() {
        User user = new User();
        setId(user, 4L);
        user.setEmail("ada@example.com");
        when(authTokenRepository.findByUserIdAndTypeAndUsedAtIsNull(4L, AuthTokenType.EMAIL_VERIFY))
                .thenReturn(List.of());
        when(authTokenRepository.save(any(AuthToken.class))).thenAnswer(inv -> inv.getArgument(0));

        authTokenService.sendEmailVerification(user);

        ArgumentCaptor<AuthToken> cap = ArgumentCaptor.forClass(AuthToken.class);
        verify(authTokenRepository).save(cap.capture());
        assertThat(cap.getValue().getTokenHash()).hasSize(64);
        assertThat(cap.getValue().getType()).isEqualTo(AuthTokenType.EMAIL_VERIFY);
        verify(emailSender).send(org.mockito.ArgumentMatchers.eq("ada@example.com"), any(), any());
    }

    private static AuthToken token(String hash, AuthTokenType type, Instant expires, Instant usedAt) {
        AuthToken token = new AuthToken();
        token.setUserId(1L);
        token.setType(type);
        token.setTokenHash(hash);
        token.setExpiresAt(expires);
        token.setUsedAt(usedAt);
        return token;
    }

    private static void setId(User user, long id) {
        try {
            var f = User.class.getDeclaredField("id");
            f.setAccessible(true);
            f.set(user, id);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
