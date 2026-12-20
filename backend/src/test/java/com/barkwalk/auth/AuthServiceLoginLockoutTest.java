package com.barkwalk.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.barkwalk.auth.dto.AuthDtos.LoginRequest;
import com.barkwalk.auth.jwt.JwtService;
import com.barkwalk.auth.ratelimit.RecipientEmailRateLimiter;
import com.barkwalk.common.AuditLogRepository;
import com.barkwalk.common.Role;
import com.barkwalk.user.domain.User;
import com.barkwalk.user.repository.ProfileRepository;
import com.barkwalk.user.repository.RefreshTokenRepository;
import com.barkwalk.user.repository.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class AuthServiceLoginLockoutTest {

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
    private AuditLogRepository auditLogRepository;
    @Mock
    private RecipientEmailRateLimiter recipientEmailRateLimiter;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        LoginLockoutService lockout = new LoginLockoutService(auditLogRepository, Clock.systemUTC());
        authService = new AuthService(
                userRepository,
                profileRepository,
                refreshTokenRepository,
                passwordEncoder,
                jwtService,
                authenticationManager,
                legalProperties,
                authTokenService,
                lockout,
                recipientEmailRateLimiter);
        User user = new User();
        user.setEmail("user@example.com");
        user.setRoles(Set.of(Role.USER));
        user.setEnabled(true);
        when(userRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(Optional.of(user));
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("bad"));
    }

    @Test
    void sixthFailedLoginIsRejectedWithoutWaiting() {
        LoginRequest request = new LoginRequest("user@example.com", "WrongPassword12");
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> authService.login(request, "10.0.0.1"))
                    .isInstanceOf(ResponseStatusException.class);
        }

        long started = System.nanoTime();
        assertThatThrownBy(() -> authService.login(request, "10.0.0.1"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(rse.getReason()).isEqualTo("Identifiants invalides");
                });
        long elapsedMs = Duration.ofNanos(System.nanoTime() - started).toMillis();
        assertThat(elapsedMs).isLessThan(100L);
    }
}
