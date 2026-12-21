package com.barkwalk.auth;

import com.barkwalk.admin.dto.AdminDtos.InvitationCreateRequest;
import com.barkwalk.admin.dto.AdminDtos.InvitationResponse;
import com.barkwalk.admin.dto.AdminDtos.InvitationSendResponse;
import com.barkwalk.auth.domain.AccountInvitation;
import com.barkwalk.auth.dto.AuthDtos.AcceptInvitationRequest;
import com.barkwalk.auth.dto.AuthDtos.InvitationPreviewResponse;
import com.barkwalk.auth.dto.AuthDtos.TokenResponse;
import com.barkwalk.auth.ratelimit.RecipientEmailRateLimiter;
import com.barkwalk.auth.ratelimit.RecipientEmailRateLimiter.Kind;
import com.barkwalk.auth.repository.AccountInvitationRepository;
import com.barkwalk.common.Role;
import com.barkwalk.common.SecurityUtils;
import com.barkwalk.user.domain.Profile;
import com.barkwalk.user.domain.User;
import com.barkwalk.user.repository.ProfileRepository;
import com.barkwalk.user.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

// Invitations admin : création de compte ou connexion d'un compte existant, par lien e-mail.
@Service
public class InvitationService {
    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_INVITE_SENT = "INVITE_SENT";
    private static final String STATUS_LOGIN_SENT = "LOGIN_SENT";

    private final AccountInvitationRepository invitationRepository;
    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final AuthTokenService authTokenService;
    private final AuthService authService;
    private final PasswordEncoder passwordEncoder;
    private final LegalProperties legalProperties;
    private final RecipientEmailRateLimiter recipientEmailRateLimiter;

    public InvitationService(
            AccountInvitationRepository invitationRepository,
            UserRepository userRepository,
            ProfileRepository profileRepository,
            AuthTokenService authTokenService,
            AuthService authService,
            PasswordEncoder passwordEncoder,
            LegalProperties legalProperties,
            RecipientEmailRateLimiter recipientEmailRateLimiter) {
        this.invitationRepository = invitationRepository;
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.authTokenService = authTokenService;
        this.authService = authService;
        this.passwordEncoder = passwordEncoder;
        this.legalProperties = legalProperties;
        this.recipientEmailRateLimiter = recipientEmailRateLimiter;
    }

    @Transactional
    public InvitationSendResponse send(InvitationCreateRequest request) {
        String email = normalizeEmail(request.email());
        String firstName = blankToNull(request.firstName());
        String lastName = blankToNull(request.lastName());
        Optional<User> existing = userRepository.findByEmailIgnoreCase(email);
        if (existing.isPresent()) {
            User user = existing.get();
            if (!user.isEnabled() || user.isDeleted()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Impossible d'inviter cette adresse");
            }
            requireRecipientQuota(email);
            authTokenService.sendAdminLoginInvite(user);
            return new InvitationSendResponse(email, STATUS_LOGIN_SENT);
        }
        requireRecipientQuota(email);
        revokePendingForEmail(email);
        String raw = persistInvitation(email, firstName, lastName, SecurityUtils.currentUserId());
        authTokenService.sendAccountInvitation(email, raw, firstName);
        return new InvitationSendResponse(email, STATUS_INVITE_SENT);
    }

    @Transactional(readOnly = true)
    public List<InvitationResponse> listPending() {
        Instant now = Instant.now();
        return invitationRepository
                .findByAcceptedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(now)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public InvitationSendResponse resend(Long id) {
        AccountInvitation invitation = pendingInvitation(id);
        Optional<User> existing = userRepository.findByEmailIgnoreCase(invitation.getEmail());
        if (existing.isPresent()) {
            User user = existing.get();
            if (user.isEnabled() && !user.isDeleted()) {
                invitation.setRevokedAt(Instant.now());
                invitationRepository.save(invitation);
                requireRecipientQuota(invitation.getEmail());
                authTokenService.sendAdminLoginInvite(user);
                return new InvitationSendResponse(invitation.getEmail(), STATUS_LOGIN_SENT);
            }
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Impossible d'inviter cette adresse");
        }
        requireRecipientQuota(invitation.getEmail());
        String raw = rotateToken(invitation);
        invitationRepository.save(invitation);
        authTokenService.sendAccountInvitation(invitation.getEmail(), raw, invitation.getFirstName());
        return new InvitationSendResponse(invitation.getEmail(), STATUS_INVITE_SENT);
    }

    @Transactional
    public void revoke(Long id) {
        AccountInvitation invitation = pendingInvitation(id);
        invitation.setRevokedAt(Instant.now());
        invitationRepository.save(invitation);
    }

    @Transactional(readOnly = true)
    public InvitationPreviewResponse preview(String rawToken) {
        AccountInvitation invitation = validInvitation(rawToken);
        return new InvitationPreviewResponse(
                invitation.getEmail(), invitation.getFirstName(), invitation.getLastName());
    }

    @Transactional
    public TokenResponse accept(AcceptInvitationRequest request) {
        if (!request.acceptTerms()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Terms must be accepted");
        }
        authService.assertPasswordPolicy(request.password());
        AccountInvitation invitation = validInvitation(request.token());
        if (userRepository.existsByEmailIgnoreCase(invitation.getEmail())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Un compte existe déjà. Connectez-vous pour continuer.");
        }
        int updated = invitationRepository.consumeIfValid(AuthTokenService.sha256(request.token().trim()), Instant.now());
        if (updated != 1) {
            throw invalidToken();
        }
        User user = new User();
        user.setEmail(invitation.getEmail());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setEmailVerified(true);
        user.setEnabled(true);
        user.setRoles(Set.of(Role.USER));
        user.setTermsAcceptedAt(Instant.now());
        user.setTermsVersion(legalProperties.getTermsVersion());
        user.setLastLoginAt(Instant.now());
        try {
            user = userRepository.save(user);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Un compte existe déjà. Connectez-vous pour continuer.");
        }

        Profile profile = new Profile();
        profile.setUserId(user.getId());
        profile.setFirstName(request.firstName().trim());
        profile.setLastName(request.lastName().trim());
        profile.setCommunityOrgStatus("NONE");
        profile.setReviewStatus("VALIDATED");
        profileRepository.save(profile);
        return authService.issueSession(user);
    }

    private String persistInvitation(String email, String firstName, String lastName, Long invitedBy) {
        String raw = authTokenService.newRawToken();
        AccountInvitation invitation = new AccountInvitation();
        invitation.setEmail(email);
        invitation.setFirstName(firstName);
        invitation.setLastName(lastName);
        invitation.setTokenHash(AuthTokenService.sha256(raw));
        invitation.setInvitedBy(invitedBy);
        invitation.setExpiresAt(Instant.now().plus(AuthTokenService.INVITATION_TTL));
        invitation.setCreatedAt(Instant.now());
        invitationRepository.save(invitation);
        return raw;
    }

    private String rotateToken(AccountInvitation invitation) {
        String raw = authTokenService.newRawToken();
        invitation.setTokenHash(AuthTokenService.sha256(raw));
        invitation.setExpiresAt(Instant.now().plus(AuthTokenService.INVITATION_TTL));
        return raw;
    }

    private void revokePendingForEmail(String email) {
        Instant now = Instant.now();
        for (AccountInvitation previous :
                invitationRepository.findByEmailIgnoreCaseAndAcceptedAtIsNullAndRevokedAtIsNull(email)) {
            previous.setRevokedAt(now);
            invitationRepository.save(previous);
        }
    }

    private AccountInvitation pendingInvitation(Long id) {
        AccountInvitation invitation = invitationRepository
                .findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invitation introuvable"));
        Instant now = Instant.now();
        if (invitation.getAcceptedAt() != null
                || invitation.getRevokedAt() != null
                || !invitation.getExpiresAt().isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invitation plus active");
        }
        return invitation;
    }

    private AccountInvitation validInvitation(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw invalidToken();
        }
        AccountInvitation invitation = invitationRepository
                .findByTokenHash(AuthTokenService.sha256(rawToken.trim()))
                .orElseThrow(this::invalidToken);
        Instant now = Instant.now();
        if (invitation.getAcceptedAt() != null
                || invitation.getRevokedAt() != null
                || !invitation.getExpiresAt().isAfter(now)) {
            throw invalidToken();
        }
        return invitation;
    }

    private InvitationResponse toResponse(AccountInvitation invitation) {
        return new InvitationResponse(
                invitation.getId(),
                invitation.getEmail(),
                invitation.getFirstName(),
                invitation.getLastName(),
                invitation.getExpiresAt(),
                invitation.getCreatedAt(),
                STATUS_PENDING);
    }

    private void requireRecipientQuota(String email) {
        if (!recipientEmailRateLimiter.tryAcquire(email, Kind.INVITATION)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Trop d'invitations pour cette adresse");
        }
    }

    private ResponseStatusException invalidToken() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invitation invalide ou expirée");
    }

    private static String normalizeEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Adresse e-mail invalide");
        }
        return email.trim().toLowerCase();
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
