package com.barkwalk.admin.service;

import com.barkwalk.admin.dto.AdminDtos.AdminUserResponse;
import com.barkwalk.common.AuditService;
import com.barkwalk.common.Role;
import com.barkwalk.common.SecurityUtils;
import com.barkwalk.user.domain.Profile;
import com.barkwalk.user.domain.User;
import com.barkwalk.user.repository.ProfileRepository;
import com.barkwalk.user.repository.UserRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

// Recherche de comptes et affectation des rôles par un administrateur.
@Service
public class AdminUserService {
    private static final int SEARCH_LIMIT = 20;
    private static final int MIN_QUERY = 2;
    private static final int MAX_QUERY = 80;

    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final AuditService auditService;

    public AdminUserService(
            UserRepository userRepository, ProfileRepository profileRepository, AuditService auditService) {
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<AdminUserResponse> search(String query) {
        String q = normalizeQuery(query);
        if (q.length() < MIN_QUERY) {
            return List.of();
        }
        List<User> users = userRepository.searchActive(escapeLike(q), PageRequest.of(0, SEARCH_LIMIT));
        return toResponses(users);
    }

    @Transactional
    public AdminUserResponse updateRoles(Long userId, Set<Role> requested) {
        User user = userRepository
                .findByIdForUpdate(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Compte introuvable"));
        if (user.isDeleted()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Compte introuvable");
        }
        Set<Role> next = normalizeRoles(requested);
        boolean removingAdmin = user.getRoles().contains(Role.ADMIN) && !next.contains(Role.ADMIN);
        if (removingAdmin && userRepository.countActiveByRole(Role.ADMIN) <= 1) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Impossible de retirer le dernier administrateur");
        }
        Set<Role> previous = EnumSet.copyOf(user.getRoles().isEmpty() ? EnumSet.of(Role.USER) : user.getRoles());
        user.getRoles().clear();
        user.getRoles().addAll(next);
        user.setUpdatedAt(Instant.now());
        userRepository.save(user);
        syncCommunityOrg(user.getId(), next.contains(Role.COMMUNITY_ORG));
        auditService.log(
                SecurityUtils.currentUserId(),
                "USER_ROLES_UPDATE",
                "USER",
                user.getId(),
                previous.stream().map(Enum::name).sorted().collect(Collectors.joining(","))
                        + " -> "
                        + next.stream().map(Enum::name).sorted().collect(Collectors.joining(",")));
        return toResponses(List.of(user)).getFirst();
    }

    static String normalizeQuery(String query) {
        if (query == null) {
            return "";
        }
        String trimmed = query.trim();
        if (trimmed.length() > MAX_QUERY) {
            return trimmed.substring(0, MAX_QUERY);
        }
        return trimmed;
    }

    static String escapeLike(String value) {
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    static Set<Role> normalizeRoles(Set<Role> requested) {
        if (requested == null || requested.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Au moins un rôle est requis");
        }
        EnumSet<Role> next = EnumSet.noneOf(Role.class);
        for (Role role : requested) {
            if (role == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rôle invalide");
            }
            next.add(role);
        }
        next.add(Role.USER);
        if (next.contains(Role.COMMUNITY_ORG)) {
            next.add(Role.MEMBER);
        }
        return next;
    }

    private void syncCommunityOrg(Long userId, boolean organizer) {
        profileRepository.findById(userId).ifPresent(profile -> {
            if (organizer && !profile.isCommunityOrgRevoked()) {
                profile.setCommunityOrgStatus("ACTIVE");
                profile.setUpdatedAt(Instant.now());
                profileRepository.save(profile);
            } else if (!organizer && profile.isCommunityOrgActive()) {
                profile.setCommunityOrgStatus("NONE");
                profile.setUpdatedAt(Instant.now());
                profileRepository.save(profile);
            }
        });
    }

    private List<AdminUserResponse> toResponses(List<User> users) {
        if (users.isEmpty()) {
            return List.of();
        }
        List<Long> ids = users.stream().map(User::getId).toList();
        Map<Long, Profile> profiles = new LinkedHashMap<>();
        for (Profile profile : profileRepository.findAllById(ids)) {
            profiles.put(profile.getUserId(), profile);
        }
        List<AdminUserResponse> result = new ArrayList<>();
        for (User user : users) {
            Profile profile = profiles.get(user.getId());
            List<String> roles = user.getRoles().stream()
                    .sorted(Comparator.comparing(Enum::name))
                    .map(Enum::name)
                    .toList();
            result.add(new AdminUserResponse(
                    user.getId(),
                    user.getEmail(),
                    profile == null ? "" : profile.getFirstName(),
                    profile == null ? "" : profile.getLastName(),
                    profile == null ? null : profile.getPseudo(),
                    roles));
        }
        return result;
    }
}
