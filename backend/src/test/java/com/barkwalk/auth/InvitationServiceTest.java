package com.barkwalk.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barkwalk.admin.dto.AdminDtos.InvitationCreateRequest;
import com.barkwalk.admin.dto.AdminDtos.InvitationSendResponse;
import com.barkwalk.auth.domain.AccountInvitation;
import com.barkwalk.auth.dto.AuthDtos.AcceptInvitationRequest;
import com.barkwalk.auth.dto.AuthDtos.TokenResponse;
import com.barkwalk.auth.ratelimit.RecipientEmailRateLimiter;
import com.barkwalk.auth.ratelimit.RecipientEmailRateLimiter.Kind;
import com.barkwalk.auth.repository.AccountInvitationRepository;
import com.barkwalk.common.Role;
import com.barkwalk.support.SecurityTestSupport;
import com.barkwalk.user.domain.Profile;
import com.barkwalk.user.domain.User;
import com.barkwalk.user.repository.ProfileRepository;
import com.barkwalk.user.repository.UserRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class InvitationServiceTest {

    @Mock
    private AccountInvitationRepository invitationRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ProfileRepository profileRepository;
    @Mock
    private AuthTokenService authTokenService;
    @Mock
    private AuthService authService;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private LegalProperties legalProperties;
    @Mock
    private RecipientEmailRateLimiter recipientEmailRateLimiter;

    @InjectMocks
    private InvitationService invitationService;

    @AfterEach
    void clear() {
        SecurityTestSupport.clear();
    }

    @Test
    void send_createsInvitationForUnknownEmail() {
        SecurityTestSupport.authenticate(9L, "admin@example.com", Role.ADMIN);
        when(userRepository.findByEmailIgnoreCase("ada@example.com")).thenReturn(Optional.empty());
        when(recipientEmailRateLimiter.tryAcquire("ada@example.com", Kind.INVITATION)).thenReturn(true);
        when(invitationRepository.findByEmailIgnoreCaseAndAcceptedAtIsNullAndRevokedAtIsNull("ada@example.com"))
                .thenReturn(List.of());
        when(authTokenService.newRawToken()).thenReturn("raw-invite-token");
        when(invitationRepository.save(any(AccountInvitation.class))).thenAnswer(inv -> inv.getArgument(0));

        InvitationSendResponse response =
                invitationService.send(new InvitationCreateRequest("Ada@Example.com", "Ada", "Lovelace"));

        assertThat(response.status()).isEqualTo("INVITE_SENT");
        ArgumentCaptor<AccountInvitation> cap = ArgumentCaptor.forClass(AccountInvitation.class);
        verify(invitationRepository).save(cap.capture());
        assertThat(cap.getValue().getEmail()).isEqualTo("ada@example.com");
        assertThat(cap.getValue().getTokenHash()).isEqualTo(AuthTokenService.sha256("raw-invite-token"));
        Instant expiresAt = cap.getValue().getExpiresAt();
        Instant now = Instant.now();
        assertThat(expiresAt).isAfter(now.plus(6, ChronoUnit.DAYS));
        assertThat(expiresAt).isBefore(now.plus(8, ChronoUnit.DAYS));
        verify(authTokenService).sendAccountInvitation("ada@example.com", "raw-invite-token", "Ada");
    }

    // L'invitation de création de compte reste valable 7 jours.
    @Test
    void send_accountInvitationExpiresAfterSevenDays() {
        SecurityTestSupport.authenticate(9L, "admin@example.com", Role.ADMIN);
        when(userRepository.findByEmailIgnoreCase("ada@example.com")).thenReturn(Optional.empty());
        when(recipientEmailRateLimiter.tryAcquire("ada@example.com", Kind.INVITATION)).thenReturn(true);
        when(invitationRepository.findByEmailIgnoreCaseAndAcceptedAtIsNullAndRevokedAtIsNull("ada@example.com"))
                .thenReturn(List.of());
        when(authTokenService.newRawToken()).thenReturn("raw-invite-token");
        when(invitationRepository.save(any(AccountInvitation.class))).thenAnswer(inv -> inv.getArgument(0));

        Instant before = Instant.now();
        invitationService.send(new InvitationCreateRequest("ada@example.com", "Ada", "Lovelace"));
        Instant after = Instant.now();

        ArgumentCaptor<AccountInvitation> cap = ArgumentCaptor.forClass(AccountInvitation.class);
        verify(invitationRepository).save(cap.capture());
        Instant expiresAt = cap.getValue().getExpiresAt();
        assertThat(expiresAt).isAfterOrEqualTo(before.plus(AuthTokenService.INVITATION_TTL));
        assertThat(expiresAt).isBeforeOrEqualTo(after.plus(AuthTokenService.INVITATION_TTL));
    }

    @Test
    void send_loginInviteWhenAccountExists() {
        User user = enabledUser(3L, "ada@example.com");
        when(userRepository.findByEmailIgnoreCase("ada@example.com")).thenReturn(Optional.of(user));
        when(recipientEmailRateLimiter.tryAcquire("ada@example.com", Kind.INVITATION)).thenReturn(true);

        InvitationSendResponse response =
                invitationService.send(new InvitationCreateRequest("ada@example.com", null, null));

        assertThat(response.status()).isEqualTo("LOGIN_SENT");
        verify(authTokenService).sendAdminLoginInvite(user);
        verify(invitationRepository, never()).save(any());
    }

    @Test
    void accept_createsVerifiedUserAndSession() {
        AccountInvitation invitation = pending("ada@example.com");
        when(invitationRepository.findByTokenHash(AuthTokenService.sha256("raw"))).thenReturn(Optional.of(invitation));
        when(userRepository.existsByEmailIgnoreCase("ada@example.com")).thenReturn(false);
        when(invitationRepository.consumeIfValid(eq(AuthTokenService.sha256("raw")), any())).thenReturn(1);
        when(passwordEncoder.encode("Secret12chars!")).thenReturn("hash");
        when(legalProperties.getTermsVersion()).thenReturn("2026-12");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User user = inv.getArgument(0);
            setId(user, 12L);
            return user;
        });
        when(profileRepository.save(any(Profile.class))).thenAnswer(inv -> inv.getArgument(0));
        TokenResponse tokens = new TokenResponse("a", "r", "Bearer", 15, Set.of("USER"));
        when(authService.issueSession(any(User.class))).thenReturn(tokens);

        TokenResponse result = invitationService.accept(
                new AcceptInvitationRequest("raw", "Secret12chars!", "Ada", "Lovelace", true));

        assertThat(result).isSameAs(tokens);
        ArgumentCaptor<User> userCap = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCap.capture());
        assertThat(userCap.getValue().isEmailVerified()).isTrue();
        assertThat(userCap.getValue().getRoles()).containsExactly(Role.USER);
    }

    @Test
    void listPending_mapsOpenInvitations() {
        AccountInvitation invitation = pending("ada@example.com");
        invitation.setFirstName("Ada");
        invitation.setLastName("Lovelace");
        invitation.setCreatedAt(Instant.now());
        setInvitationId(invitation, 7L);
        when(invitationRepository.findByAcceptedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
                        any(Instant.class)))
                .thenReturn(List.of(invitation));

        var pending = invitationService.listPending();

        assertThat(pending).hasSize(1);
        assertThat(pending.getFirst().id()).isEqualTo(7L);
        assertThat(pending.getFirst().email()).isEqualTo("ada@example.com");
        assertThat(pending.getFirst().status()).isEqualTo("PENDING");
    }

    @Test
    void resend_rotatesTokenWhenAccountStillMissing() {
        AccountInvitation invitation = pending("ada@example.com");
        invitation.setFirstName("Ada");
        setInvitationId(invitation, 7L);
        when(invitationRepository.findById(7L)).thenReturn(Optional.of(invitation));
        when(userRepository.findByEmailIgnoreCase("ada@example.com")).thenReturn(Optional.empty());
        when(recipientEmailRateLimiter.tryAcquire("ada@example.com", Kind.INVITATION)).thenReturn(true);
        when(authTokenService.newRawToken()).thenReturn("rotated-token");
        when(invitationRepository.save(invitation)).thenReturn(invitation);

        InvitationSendResponse response = invitationService.resend(7L);

        assertThat(response.status()).isEqualTo("INVITE_SENT");
        assertThat(invitation.getTokenHash()).isEqualTo(AuthTokenService.sha256("rotated-token"));
        verify(authTokenService).sendAccountInvitation("ada@example.com", "rotated-token", "Ada");
    }

    @Test
    void resend_sendsLoginInviteWhenAccountAppeared() {
        AccountInvitation invitation = pending("ada@example.com");
        setInvitationId(invitation, 7L);
        User user = enabledUser(3L, "ada@example.com");
        when(invitationRepository.findById(7L)).thenReturn(Optional.of(invitation));
        when(userRepository.findByEmailIgnoreCase("ada@example.com")).thenReturn(Optional.of(user));
        when(recipientEmailRateLimiter.tryAcquire("ada@example.com", Kind.INVITATION)).thenReturn(true);
        when(invitationRepository.save(invitation)).thenReturn(invitation);

        InvitationSendResponse response = invitationService.resend(7L);

        assertThat(response.status()).isEqualTo("LOGIN_SENT");
        assertThat(invitation.getRevokedAt()).isNotNull();
        verify(authTokenService).sendAdminLoginInvite(user);
    }

    @Test
    void revoke_marksInvitationInactive() {
        AccountInvitation invitation = pending("ada@example.com");
        setInvitationId(invitation, 7L);
        when(invitationRepository.findById(7L)).thenReturn(Optional.of(invitation));
        when(invitationRepository.save(invitation)).thenReturn(invitation);

        invitationService.revoke(7L);

        assertThat(invitation.getRevokedAt()).isNotNull();
        verify(invitationRepository).save(invitation);
    }

    @Test
    void preview_returnsInviteeNames() {
        AccountInvitation invitation = pending("ada@example.com");
        invitation.setFirstName("Ada");
        invitation.setLastName("Lovelace");
        when(invitationRepository.findByTokenHash(AuthTokenService.sha256("raw"))).thenReturn(Optional.of(invitation));

        var preview = invitationService.preview("raw");

        assertThat(preview.email()).isEqualTo("ada@example.com");
        assertThat(preview.firstName()).isEqualTo("Ada");
        assertThat(preview.lastName()).isEqualTo("Lovelace");
    }

    @Test
    void preview_rejectsExpiredInvitation() {
        AccountInvitation invitation = pending("ada@example.com");
        invitation.setExpiresAt(Instant.now().minus(1, ChronoUnit.HOURS));
        when(invitationRepository.findByTokenHash(AuthTokenService.sha256("raw"))).thenReturn(Optional.of(invitation));

        assertThatThrownBy(() -> invitationService.preview("raw"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private static AccountInvitation pending(String email) {
        AccountInvitation invitation = new AccountInvitation();
        invitation.setEmail(email);
        invitation.setExpiresAt(Instant.now().plus(2, ChronoUnit.DAYS));
        return invitation;
    }

    private static User enabledUser(long id, String email) {
        User user = new User();
        setId(user, id);
        user.setEmail(email);
        user.setEnabled(true);
        user.setDeleted(false);
        return user;
    }

    private static void setId(User user, long id) {
        try {
            var field = User.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(user, id);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void setInvitationId(AccountInvitation invitation, long id) {
        try {
            var field = AccountInvitation.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(invitation, id);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
