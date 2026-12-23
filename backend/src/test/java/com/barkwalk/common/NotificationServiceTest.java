package com.barkwalk.common;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barkwalk.auth.AppPublicUrlProperties;
import com.barkwalk.user.domain.Profile;
import com.barkwalk.user.domain.User;
import com.barkwalk.user.repository.ProfileRepository;
import com.barkwalk.user.repository.UserRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private EmailSender emailSender;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ProfileRepository profileRepository;
    @Mock
    private AppPublicUrlProperties appPublicUrlProperties;

    @InjectMocks
    private NotificationService notificationService;

    @BeforeEach
    void publicUrl() {
        org.mockito.Mockito.lenient().when(appPublicUrlProperties.getPublicUrl()).thenReturn("https://barkwalk.fr");
        org.mockito.Mockito.lenient().when(profileRepository.findById(org.mockito.ArgumentMatchers.anyLong()))
                .thenReturn(Optional.empty());
    }

    // Notifie l'annulation d'une balade avec le motif.
    @Test
    void notifyWalkCancelledByStaff_sendsEmail() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user(1L, "destinataire@example.com")));

        notificationService.notifyWalkCancelledByStaff(10L, 1L, "météo");

        verify(emailSender)
                .send(eq("destinataire@example.com"), contains("annulée"), contains("météo"));
    }

    // Propose une place libérée en liste d'attente.
    @Test
    void notifyWaitlistOffer_sendsEmail() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user(1L, "destinataire@example.com")));

        notificationService.notifyWaitlistOffer(10L, 1L, 55L);

        verify(emailSender)
                .send(eq("destinataire@example.com"), contains("place"), contains("55"));
    }

    // Rappelle l'échéance d'un document chien.
    @Test
    void notifyDocReminder_sendsEmail() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user(1L, "destinataire@example.com")));

        notificationService.notifyDocReminder(1L, "Rex", "RABIES", 7);

        verify(emailSender).send(eq("destinataire@example.com"), contains("7 jour"), contains("Rex"));
    }

    // Envoie le rappel de balade du lendemain.
    @Test
    void notifyWalkTomorrow_sendsEmailWithTitle() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user(1L, "destinataire@example.com")));

        notificationService.notifyWalkTomorrow(10L, 1L, "Balade forêt");

        verify(emailSender)
                .send(eq("destinataire@example.com"), contains("demain"), contains("Balade forêt"));
    }

    // Utilise le numéro de balade si le titre est absent.
    @Test
    void notifyWalkTomorrow_usesWalkIdWhenNoTitle() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user(1L, "destinataire@example.com")));

        notificationService.notifyWalkTomorrow(10L, 1L, null);

        verify(emailSender).send(eq("destinataire@example.com"), contains("demain"), contains("n° 10"));
    }

    // Accepte un destinataire inconnu sans lever d'exception.
    @Test
    void notifyWalkCancelledByStaff_toleratesUnknownUser() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        notificationService.notifyWalkCancelledByStaff(10L, 99L, null);

        verify(emailSender).send(eq(null), anyString(), anyString());
    }

    // Confirme la validation sous réserve documentaire.
    @Test
    void notifyDogValidated_withGrace_mailsOwner() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user(1L, "lea@example.com")));
        when(profileRepository.findById(1L)).thenReturn(Optional.of(profile(1L, "Léa")));

        notificationService.notifyDogValidated(1L, "Donald", java.time.LocalDate.of(2026, 12, 31));

        verify(emailSender)
                .send(eq("lea@example.com"), contains("sous réserve"), contains("huit jours"));
        verify(emailSender)
                .send(eq("lea@example.com"), contains("sous réserve"), contains("31 décembre 2026"));
    }

    // Informe le maître et les administrateurs du dossier en cours.
    @Test
    void notifyDogDossierInProgress_mailsOwnerAndAdmins() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user(1L, "lea@example.com")));
        when(profileRepository.findById(1L)).thenReturn(Optional.of(profile(1L, "Léa")));
        User admin = user(2L, "admin@example.com");
        when(userRepository.findActiveByRole(Role.ADMIN)).thenReturn(List.of(admin));
        when(profileRepository.findById(2L)).thenReturn(Optional.of(profile(2L, "Camille")));

        notificationService.notifyDogDossierInProgress(1L, "Donald");

        verify(emailSender)
                .send(eq("lea@example.com"), contains("en cours"), contains("Donald"));
        verify(emailSender)
                .send(eq("admin@example.com"), contains("attend votre examen"), contains("Donald"));
        verify(emailSender)
                .send(eq("admin@example.com"), contains("attend votre examen"), contains("https://barkwalk.fr/admin"));
    }

    // N'envoie pas le mail d'examen à l'administrateur qui a lui-même déposé le dossier.
    @Test
    void notifyDogDossierInProgress_skipsRequesterWhenOtherAdminsExist() {
        when(userRepository.findById(2L)).thenReturn(Optional.of(user(2L, "admin@example.com")));
        User requesterAdmin = user(2L, "admin@example.com");
        User otherAdmin = user(3L, "autre-admin@example.com");
        when(userRepository.findActiveByRole(Role.ADMIN)).thenReturn(List.of(requesterAdmin, otherAdmin));

        notificationService.notifyDogDossierInProgress(2L, "Rex");

        verify(emailSender).send(eq("admin@example.com"), contains("en cours"), contains("Rex"));
        verify(emailSender, never()).send(eq("admin@example.com"), contains("attend votre examen"), anyString());
        verify(emailSender).send(eq("autre-admin@example.com"), contains("attend votre examen"), contains("Rex"));
    }

    private static User user(Long id, String email) {
        User user = new User();
        setId(user, id);
        user.setEmail(email);
        user.setPasswordHash("n/a");
        user.setEnabled(true);
        user.setDeleted(false);
        return user;
    }

    private static Profile profile(Long userId, String firstName) {
        Profile profile = new Profile();
        profile.setUserId(userId);
        profile.setFirstName(firstName);
        return profile;
    }

    private static void setId(User user, Long id) {
        try {
            var field = User.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(user, id);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
