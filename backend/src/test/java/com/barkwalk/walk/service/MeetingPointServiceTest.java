package com.barkwalk.walk.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barkwalk.city.repository.CityRepository;
import com.barkwalk.common.Role;
import com.barkwalk.support.SecurityTestSupport;
import com.barkwalk.user.repository.ProfileRepository;
import com.barkwalk.walk.domain.MeetingPoint;
import com.barkwalk.walk.dto.MeetingPointDtos.MeetingPointCreateRequest;
import com.barkwalk.walk.dto.MeetingPointDtos.MeetingPointResponse;
import com.barkwalk.walk.repository.MeetingPointRepository;
import com.barkwalk.walker.domain.WalkerProfile;
import com.barkwalk.walker.repository.WalkerProfileRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class MeetingPointServiceTest {

    @Mock private MeetingPointRepository meetingPointRepository;
    @Mock private CityRepository cityRepository;
    @Mock private WalkerProfileRepository walkerProfileRepository;
    @Mock private ProfileRepository profileRepository;

    @InjectMocks
    private MeetingPointService meetingPointService;

    @AfterEach
    void clear() {
        SecurityTestSupport.clear();
    }

    /** Retourne les points actifs de la commune sous forme de DTO. */
    @Test
    void listByCity_mapsRepositoryRows() {
        MeetingPoint mp = meetingPoint(1L, 5L, "Parc Tête d'Or", "1 Av. du Général Eisenhower");
        when(meetingPointRepository.findByCityIdAndActiveTrue(5L)).thenReturn(List.of(mp));

        List<MeetingPointResponse> result = meetingPointService.listByCity(5L);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).id()).isEqualTo(1L);
        assertThat(result.get(0).cityId()).isEqualTo(5L);
        assertThat(result.get(0).name()).isEqualTo("Parc Tête d'Or");
    }

    /** Rejette la création si la commune est inconnue. */
    @Test
    void create_rejectsUnknownCity() {
        SecurityTestSupport.authenticate(1L, "admin@example.com", Role.ADMIN);
        when(cityRepository.existsById(99L)).thenReturn(false);

        MeetingPointCreateRequest request =
                new MeetingPointCreateRequest(99L, "Point test", "Rue inconnue", 48.8, 2.3);

        assertThatThrownBy(() -> meetingPointService.create(request))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    /** Persiste le nom et l'adresse après suppression des espaces en tête et queue. */
    @Test
    void create_persistsTrimmedNameAndAddress() {
        SecurityTestSupport.authenticate(1L, "admin@example.com", Role.ADMIN);
        when(cityRepository.existsById(2L)).thenReturn(true);
        when(meetingPointRepository.findByCityId(2L)).thenReturn(List.of());
        when(meetingPointRepository.countByCreatedByAndCreatedAtGreaterThanEqual(any(), any())).thenReturn(0L);
        when(meetingPointRepository.save(any(MeetingPoint.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        MeetingPointCreateRequest request =
                new MeetingPointCreateRequest(2L, "  Jardin public  ", "  12 Rue de la Paix  ", 45.7, 4.8);

        MeetingPointResponse response = meetingPointService.create(request);

        assertThat(response.name()).isEqualTo("Jardin public");
        assertThat(response.address()).isEqualTo("12 Rue de la Paix");
        assertThat(response.cityId()).isEqualTo(2L);
    }

    /** Désactive le point pour le retirer de la carte sans casser les balades liées. */
    @Test
    void deactivate_marksPointInactive() {
        MeetingPoint mp = meetingPoint(4L, 2L, "Jardin", "1 rue");
        when(meetingPointRepository.findById(4L)).thenReturn(Optional.of(mp));
        when(meetingPointRepository.save(mp)).thenReturn(mp);

        meetingPointService.deactivate(4L);

        assertThat(mp.isActive()).isFalse();
        verify(meetingPointRepository).save(mp);
    }

    /** Un point déjà retiré n'est plus supprimable. */
    @Test
    void deactivate_rejectsAlreadyInactive() {
        MeetingPoint mp = meetingPoint(4L, 2L, "Jardin", "1 rue");
        mp.setActive(false);
        when(meetingPointRepository.findById(4L)).thenReturn(Optional.of(mp));

        assertThatThrownBy(() -> meetingPointService.deactivate(4L))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        verify(meetingPointRepository, never()).save(any());
    }

    @Test
    void create_forbidsPlainMember() {
        SecurityTestSupport.authenticate(4L, "membre@example.com", Role.USER);
        when(walkerProfileRepository.findByUserId(4L)).thenReturn(Optional.empty());
        when(profileRepository.findById(4L)).thenReturn(Optional.empty());

        MeetingPointCreateRequest request =
                new MeetingPointCreateRequest(2L, "Jardin", "1 rue", 45.7, 4.8);

        assertThatThrownBy(() -> meetingPointService.create(request))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        verify(meetingPointRepository, never()).save(any());
    }

    @Test
    void create_allowsValidatedWalker() {
        SecurityTestSupport.authenticate(8L, "walker@example.com", Role.USER, Role.WALKER_INDEP);
        WalkerProfile profile = new WalkerProfile();
        profile.setStatus("VALIDATED");
        when(walkerProfileRepository.findByUserId(8L)).thenReturn(Optional.of(profile));
        when(cityRepository.existsById(2L)).thenReturn(true);
        when(meetingPointRepository.findByCityId(2L)).thenReturn(List.of());
        when(meetingPointRepository.countByCreatedByAndCreatedAtGreaterThanEqual(any(), any())).thenReturn(0L);
        when(meetingPointRepository.save(any(MeetingPoint.class))).thenAnswer(inv -> inv.getArgument(0));

        MeetingPointResponse response = meetingPointService.create(
                new MeetingPointCreateRequest(2L, "Parc des Hauteurs", "2 rue Test", 45.7, 4.8));

        assertThat(response.name()).isEqualTo("Parc des Hauteurs");
    }

    @Test
    void create_rejectsDuplicateNormalizedName() {
        SecurityTestSupport.authenticate(1L, "admin@example.com", Role.ADMIN);
        when(cityRepository.existsById(2L)).thenReturn(true);
        when(meetingPointRepository.findByCityId(2L))
                .thenReturn(List.of(meetingPoint(1L, 2L, "Jardin Public", "1 rue")));

        assertThatThrownBy(() -> meetingPointService.create(
                        new MeetingPointCreateRequest(2L, "  jardin   public  ", "2 rue", 45.7, 4.8)))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        verify(meetingPointRepository, never()).save(any());
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private static MeetingPoint meetingPoint(long id, long cityId, String name, String address) {
        MeetingPoint mp = new MeetingPoint();
        try {
            var f = MeetingPoint.class.getDeclaredField("id");
            f.setAccessible(true);
            f.set(mp, id);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        mp.setCityId(cityId);
        mp.setName(name);
        mp.setAddress(address);
        mp.setLat(45.7);
        mp.setLng(4.8);
        mp.setActive(true);
        return mp;
    }
}
