package com.barkwalk.user.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barkwalk.booking.service.WaitlistService;
import com.barkwalk.common.Role;
import com.barkwalk.storage.StorageService;
import com.barkwalk.support.SecurityTestSupport;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class AccountDeletionServiceTest {

    @Mock private StorageService storageService;
    @Mock private WaitlistService waitlistService;
    @Mock private EntityManager entityManager;

    private AccountDeletionService accountDeletionService;

    @BeforeEach
    void setUp() throws Exception {
        accountDeletionService = new AccountDeletionService(storageService, waitlistService);
        var f = AccountDeletionService.class.getDeclaredField("entityManager");
        f.setAccessible(true);
        f.set(accountDeletionService, entityManager);
    }

    @AfterEach
    void tearDown() {
        SecurityTestSupport.clear();
    }

    @Test
    void deleteMyAccount_deletesCollectedFilesAndAnonymizes() {
        SecurityTestSupport.authenticate(1L, "user@example.com", Role.USER);

        Query upcoming = mock(Query.class);
        when(upcoming.setParameter(anyString(), any())).thenReturn(upcoming);
        when(upcoming.getSingleResult()).thenReturn(0L);

        Query keys = mock(Query.class);
        when(keys.setParameter(anyString(), any())).thenReturn(keys);
        when(keys.getResultList()).thenReturn(List.of("profile/photo1.jpg"), List.of(), List.of("dog/rex1.jpg"),
                List.of(), List.of(), List.of(), List.of(), List.of());

        Query anonymize = mock(Query.class);
        when(anonymize.setParameter(anyString(), any())).thenReturn(anonymize);
        when(anonymize.getSingleResult()).thenReturn(1);

        when(entityManager.createNativeQuery(anyString())).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("FROM bookings")) {
                return upcoming;
            }
            if (sql.contains("w.status = 'PUBLISHED'")) {
                return upcomingWalksNone();
            }
            if (sql.contains("w.status = 'IN_PROGRESS'")) {
                return upcomingWalksNone();
            }
            if (sql.contains("barkwalk_anonymize_user")) {
                return anonymize;
            }
            return keys;
        });

        accountDeletionService.deleteMyAccount();

        verify(storageService).deleteObject("profile/photo1.jpg");
        verify(storageService).deleteObject("dog/rex1.jpg");
        verify(waitlistService).cancelActiveForUser(1L);
        verify(entityManager).createNativeQuery("SELECT barkwalk_anonymize_user(:id)");
    }

    @Test
    void deleteMyAccount_anonymizesEvenWithoutFiles() {
        SecurityTestSupport.authenticate(1L, "user@example.com", Role.USER);

        Query upcoming = mock(Query.class);
        when(upcoming.setParameter(anyString(), any())).thenReturn(upcoming);
        when(upcoming.getSingleResult()).thenReturn(0);

        Query keys = mock(Query.class);
        when(keys.setParameter(anyString(), any())).thenReturn(keys);
        when(keys.getResultList()).thenReturn(List.of());

        Query anonymize = mock(Query.class);
        when(anonymize.setParameter(anyString(), any())).thenReturn(anonymize);
        when(anonymize.getSingleResult()).thenReturn(1);

        when(entityManager.createNativeQuery(anyString())).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("FROM bookings")) {
                return upcoming;
            }
            if (sql.contains("w.status = 'PUBLISHED'")) {
                return upcomingWalksNone();
            }
            if (sql.contains("w.status = 'IN_PROGRESS'")) {
                return upcomingWalksNone();
            }
            if (sql.contains("barkwalk_anonymize_user")) {
                return anonymize;
            }
            return keys;
        });

        accountDeletionService.deleteMyAccount();

        verify(storageService, never()).deleteObject(anyString());
        verify(waitlistService).cancelActiveForUser(1L);
        verify(entityManager).createNativeQuery("SELECT barkwalk_anonymize_user(:id)");
    }

    @Test
    void deleteMyAccount_refusesUpcomingConfirmedBooking() {
        SecurityTestSupport.authenticate(1L, "user@example.com", Role.USER);

        Query upcoming = mock(Query.class);
        when(upcoming.setParameter(anyString(), any())).thenReturn(upcoming);
        when(upcoming.getSingleResult()).thenReturn(1L);
        when(entityManager.createNativeQuery(anyString())).thenReturn(upcoming);

        assertThatThrownBy(() -> accountDeletionService.deleteMyAccount())
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        verify(storageService, never()).deleteObject(anyString());
        verify(waitlistService, never()).cancelActiveForUser(any());
    }

    @Test
    void deleteMyAccount_refusesUpcomingPublishedWalk() {
        SecurityTestSupport.authenticate(1L, "user@example.com", Role.USER);

        Query upcoming = mock(Query.class);
        when(upcoming.setParameter(anyString(), any())).thenReturn(upcoming);
        when(upcoming.getSingleResult()).thenReturn(0L);
        Query upcomingWalks = mock(Query.class);
        when(upcomingWalks.setParameter(anyString(), any())).thenReturn(upcomingWalks);
        when(upcomingWalks.getSingleResult()).thenReturn(1L);
        when(entityManager.createNativeQuery(anyString())).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("FROM bookings")) {
                return upcoming;
            }
            return upcomingWalks;
        });

        assertThatThrownBy(() -> accountDeletionService.deleteMyAccount())
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        verify(storageService, never()).deleteObject(anyString());
        verify(waitlistService, never()).cancelActiveForUser(any());
    }

    @Test
    void deleteMyAccount_refusesInProgressWalk() {
        SecurityTestSupport.authenticate(1L, "user@example.com", Role.USER);

        Query upcoming = mock(Query.class);
        when(upcoming.setParameter(anyString(), any())).thenReturn(upcoming);
        when(upcoming.getSingleResult()).thenReturn(0L);
        Query inProgress = mock(Query.class);
        when(inProgress.setParameter(anyString(), any())).thenReturn(inProgress);
        when(inProgress.getSingleResult()).thenReturn(1L);
        when(entityManager.createNativeQuery(anyString())).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("FROM bookings") || sql.contains("w.status = 'PUBLISHED'")) {
                return upcoming;
            }
            return inProgress;
        });

        assertThatThrownBy(() -> accountDeletionService.deleteMyAccount())
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        verify(storageService, never()).deleteObject(anyString());
        verify(waitlistService, never()).cancelActiveForUser(any());
    }

    @Test
    void deleteMyAccount_throwsUnauthorizedWhenNotAuthenticated() {
        assertThatThrownBy(() -> accountDeletionService.deleteMyAccount())
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private static Query upcomingWalksNone() {
        Query upcomingWalks = mock(Query.class);
        when(upcomingWalks.setParameter(anyString(), any())).thenReturn(upcomingWalks);
        when(upcomingWalks.getSingleResult()).thenReturn(0L);
        return upcomingWalks;
    }
}
