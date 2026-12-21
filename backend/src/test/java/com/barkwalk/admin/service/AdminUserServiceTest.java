package com.barkwalk.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barkwalk.admin.dto.AdminDtos.AdminUserResponse;
import com.barkwalk.common.AuditService;
import com.barkwalk.common.Role;
import com.barkwalk.support.SecurityTestSupport;
import com.barkwalk.user.domain.Profile;
import com.barkwalk.user.domain.User;
import com.barkwalk.user.repository.ProfileRepository;
import com.barkwalk.user.repository.UserRepository;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class AdminUserServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private ProfileRepository profileRepository;
    @Mock
    private AuditService auditService;

    @InjectMocks
    private AdminUserService adminUserService;

    @AfterEach
    void clear() {
        SecurityTestSupport.clear();
    }

    @Test
    void searchReturnsEmptyWhenQueryTooShort() {
        assertThat(adminUserService.search("a")).isEmpty();
        verify(userRepository, never()).searchActive(anyString(), any(Pageable.class));
    }

    @Test
    void searchMapsProfilesAndEscapesLikeWildcards() {
        User user = user(4L, "lea@example.com", Role.USER, Role.MEMBER);
        Profile profile = profile(4L, "Léa", "Bernard", "lea");
        when(userRepository.searchActive(eq("l!%a"), any(Pageable.class))).thenReturn(List.of(user));
        when(profileRepository.findAllById(List.of(4L))).thenReturn(List.of(profile));

        List<AdminUserResponse> result = adminUserService.search("  l%a  ");

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().email()).isEqualTo("lea@example.com");
        assertThat(result.getFirst().firstName()).isEqualTo("Léa");
        assertThat(result.getFirst().roles()).containsExactly("MEMBER", "USER");
    }

    @Test
    void updateRolesKeepsUserAndAddsMemberForOrganizer() {
        SecurityTestSupport.authenticate(1L, "admin@example.com", Role.USER, Role.ADMIN);
        User user = user(8L, "org@example.com", Role.USER);
        Profile profile = profile(8L, "Camille", "Org", null);
        when(userRepository.findByIdForUpdate(8L)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);
        when(profileRepository.findById(8L)).thenReturn(Optional.of(profile));
        when(profileRepository.findAllById(List.of(8L))).thenReturn(List.of(profile));

        AdminUserResponse updated =
                adminUserService.updateRoles(8L, EnumSet.of(Role.COMMUNITY_ORG));

        assertThat(updated.roles()).containsExactly("COMMUNITY_ORG", "MEMBER", "USER");
        assertThat(profile.getCommunityOrgStatus()).isEqualTo("ACTIVE");
        verify(auditService).log(eq(1L), eq("USER_ROLES_UPDATE"), eq("USER"), eq(8L), anyString());
    }

    @Test
    void updateRolesRejectsRemovingLastAdmin() {
        SecurityTestSupport.authenticate(1L, "admin@example.com", Role.USER, Role.ADMIN);
        User user = user(1L, "admin@example.com", Role.USER, Role.ADMIN);
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(user));
        when(userRepository.countActiveByRole(Role.ADMIN)).thenReturn(1L);

        assertThatThrownBy(() -> adminUserService.updateRoles(1L, EnumSet.of(Role.USER)))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        verify(userRepository, never()).save(any());
    }

    @Test
    void updateRolesRejectsDeletedAccount() {
        User user = user(3L, "gone@example.com", Role.USER);
        user.setDeleted(true);
        when(userRepository.findByIdForUpdate(3L)).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> adminUserService.updateRoles(3L, Set.of(Role.USER)))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void normalizeHelpers() {
        assertThat(AdminUserService.normalizeQuery(null)).isEmpty();
        assertThat(AdminUserService.escapeLike("a_b!")).isEqualTo("a!_b!!");
        assertThatThrownBy(() -> AdminUserService.normalizeRoles(Set.of()))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(AdminUserService.normalizeRoles(EnumSet.of(Role.ADMIN))).contains(Role.USER, Role.ADMIN);
    }

    private static User user(long id, String email, Role... roles) {
        User user = new User();
        try {
            var idField = User.class.getDeclaredField("id");
            idField.setAccessible(true);
            idField.set(user, id);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        user.setEmail(email);
        user.setRoles(new HashSet<>(Set.of(roles)));
        return user;
    }

    private static Profile profile(long userId, String firstName, String lastName, String pseudo) {
        Profile profile = new Profile();
        profile.setUserId(userId);
        profile.setFirstName(firstName);
        profile.setLastName(lastName);
        profile.setPseudo(pseudo);
        return profile;
    }
}
