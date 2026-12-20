package com.barkwalk.walk.service;

import com.barkwalk.city.repository.CityRepository;
import com.barkwalk.common.Role;
import com.barkwalk.common.SecurityUtils;
import com.barkwalk.user.repository.ProfileRepository;
import com.barkwalk.walk.domain.MeetingPoint;
import com.barkwalk.walk.dto.MeetingPointDtos.MeetingPointCreateRequest;
import com.barkwalk.walk.dto.MeetingPointDtos.MeetingPointResponse;
import com.barkwalk.walk.repository.MeetingPointRepository;
import com.barkwalk.walker.repository.WalkerProfileRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

// Points de rendez-vous actifs par commune (lecture, création et retrait carte).
@Service
public class MeetingPointService {
    private static final int MAX_CREATES_PER_DAY = 20;

    private final MeetingPointRepository meetingPointRepository;
    private final CityRepository cityRepository;
    private final WalkerProfileRepository walkerProfileRepository;
    private final ProfileRepository profileRepository;

    public MeetingPointService(
            MeetingPointRepository meetingPointRepository,
            CityRepository cityRepository,
            WalkerProfileRepository walkerProfileRepository,
            ProfileRepository profileRepository) {
        this.meetingPointRepository = meetingPointRepository;
        this.cityRepository = cityRepository;
        this.walkerProfileRepository = walkerProfileRepository;
        this.profileRepository = profileRepository;
    }

    @Transactional(readOnly = true)
    public List<MeetingPointResponse> listByCity(Long cityId) {
        return meetingPointRepository.findByCityIdAndActiveTrue(cityId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public MeetingPointResponse create(MeetingPointCreateRequest request) {
        requireCreator();
        if (!cityRepository.existsById(request.cityId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "City not found");
        }
        String name = request.name().trim();
        String address = request.address().trim();
        String normalized = normalizeName(name);
        boolean duplicate = meetingPointRepository.findByCityId(request.cityId()).stream()
                .anyMatch(mp -> mp.isActive() && normalizeName(mp.getName()).equals(normalized));
        if (duplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Meeting point already exists");
        }
        Long userId = SecurityUtils.currentUserId();
        Instant since = Instant.now().minus(1, ChronoUnit.DAYS);
        if (meetingPointRepository.countByCreatedByAndCreatedAtGreaterThanEqual(userId, since)
                >= MAX_CREATES_PER_DAY) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Daily meeting point limit reached");
        }
        MeetingPoint mp = new MeetingPoint();
        mp.setCityId(request.cityId());
        mp.setName(name);
        mp.setAddress(address);
        mp.setLat(request.lat());
        mp.setLng(request.lng());
        mp.setActive(true);
        mp.setCreatedBy(userId);
        mp.setCreatedAt(Instant.now());
        return toResponse(meetingPointRepository.save(mp));
    }

    // Retire le pin de la carte. Les balades déjà liées conservent le lieu.
    @Transactional
    public void deactivate(Long id) {
        MeetingPoint mp = meetingPointRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Meeting point not found"));
        if (!mp.isActive()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Meeting point not found");
        }
        mp.setActive(false);
        meetingPointRepository.save(mp);
    }

    private void requireCreator() {
        var roles = SecurityUtils.currentUser().getRoles();
        if (roles.contains(Role.ADMIN)) {
            return;
        }
        Long userId = SecurityUtils.currentUserId();
        boolean validatedWalker = walkerProfileRepository
                .findByUserId(userId)
                .map(wp -> "VALIDATED".equals(wp.getStatus()))
                .orElse(false);
        if (validatedWalker) {
            return;
        }
        boolean activeOrg = profileRepository
                .findById(userId)
                .map(p -> p.isCommunityOrgActive())
                .orElse(false);
        if (activeOrg) {
            return;
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Meeting point creation not allowed");
    }

    static String normalizeName(String name) {
        if (name == null) {
            return "";
        }
        return name.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private MeetingPointResponse toResponse(MeetingPoint mp) {
        return new MeetingPointResponse(
                mp.getId(), mp.getCityId(), mp.getName(), mp.getAddress(), mp.getLat(), mp.getLng());
    }
}
