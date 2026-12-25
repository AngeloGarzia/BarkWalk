package com.barkwalk.dog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barkwalk.booking.domain.Booking;
import com.barkwalk.booking.repository.BookingRepository;
import com.barkwalk.common.AuditService;
import com.barkwalk.dog.domain.Dog;
import com.barkwalk.dog.domain.DogDocument;
import com.barkwalk.dog.repository.DogDocumentRepository;
import com.barkwalk.dog.repository.DogRepository;
import com.barkwalk.walk.domain.Walk;
import com.barkwalk.walk.repository.WalkRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class DogDossierServiceTest {

    @Mock
    private DogRepository dogRepository;
    @Mock
    private DogDocumentRepository documentRepository;
    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private WalkRepository walkRepository;
    @Mock
    private AuditService auditService;
    @Mock
    private com.barkwalk.common.NotificationService notificationService;

    @InjectMocks
    private DogDossierService dogDossierService;

    // Autorise la réservation si dossier validé avec docs.
    @Test
    void assertBookable_allowsValidatedWithRequiredDocs() {
        Dog dog = dog(5L, "VALIDATED");
        when(documentRepository.findByDogId(5L)).thenReturn(List.of(
                validatedDoc("VACCINATION", LocalDate.now().plusMonths(6)),
                validatedDoc("INSURANCE", LocalDate.now().plusMonths(6))));

        dogDossierService.assertBookable(dog);
        assertThat(dog.getDossierStatus()).isEqualTo("VALIDATED");
    }

    // Refuse la réservation si dossier non validé.
    @Test
    void assertBookable_rejectsUnvalidated() {
        Dog dog = dog(5L, "DRAFT");
        assertThatThrownBy(() -> dogDossierService.assertBookable(dog))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(rse.getReason()).contains("not validated");
                });
    }

    // Refuse la réservation si dossier expiré.
    @Test
    void assertBookable_rejectsExpiredDossier() {
        Dog dog = dog(5L, "EXPIRED");
        assertThatThrownBy(() -> dogDossierService.assertBookable(dog))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(rse.getReason()).contains("expired");
                });
    }

    // Expire le dossier et signale les futures réservations.
    @Test
    void refreshExpiry_marksDossierExpiredAndFlagsFutureBooking() {
        Dog dog = dog(5L, "VALIDATED");
        DogDocument vaccine = validatedDoc("VACCINATION", LocalDate.now().minusDays(1));
        DogDocument insurance = validatedDoc("INSURANCE", LocalDate.now().plusMonths(6));
        when(documentRepository.findByDogId(5L)).thenReturn(List.of(vaccine, insurance));

        Booking booking = new Booking();
        booking.setWalkId(100L);
        booking.setDogId(5L);
        booking.setStatus("CONFIRMED");
        when(bookingRepository.findByDogId(5L)).thenReturn(List.of(booking));

        Walk walk = new Walk();
        setId(walk, 100L);
        walk.setStartsAt(Instant.now().plus(3, ChronoUnit.DAYS));
        when(walkRepository.findById(100L)).thenReturn(Optional.of(walk));
        when(dogRepository.save(dog)).thenReturn(dog);
        when(bookingRepository.save(booking)).thenReturn(booking);

        dogDossierService.refreshExpiry(dog);

        assertThat(vaccine.getStatus()).isEqualTo("EXPIRED");
        assertThat(dog.getDossierStatus()).isEqualTo("EXPIRED");
        assertThat(booking.isAdminAlert()).isTrue();
        verify(documentRepository).save(vaccine);
        verify(auditService).log(eq(null), eq("DOG_DOSSIER_EXPIRED"), eq("DOG"), eq(5L), eq("scheduled"));
    }

    // Ne signale pas une réservation passée expirée.
    @Test
    void refreshExpiry_doesNotFlagPastWalk() {
        Dog dog = dog(5L, "VALIDATED");
        when(documentRepository.findByDogId(5L))
                .thenReturn(List.of(validatedDoc("VACCINATION", LocalDate.now().minusDays(1))));

        Booking booking = new Booking();
        booking.setWalkId(100L);
        booking.setStatus("CONFIRMED");
        when(bookingRepository.findByDogId(5L)).thenReturn(List.of(booking));

        Walk walk = new Walk();
        setId(walk, 100L);
        walk.setStartsAt(Instant.now().minus(1, ChronoUnit.DAYS));
        when(walkRepository.findById(100L)).thenReturn(Optional.of(walk));
        when(dogRepository.save(dog)).thenReturn(dog);

        dogDossierService.refreshExpiry(dog);

        assertThat(dog.getDossierStatus()).isEqualTo("EXPIRED");
        assertThat(booking.isAdminAlert()).isFalse();
        verify(bookingRepository, never()).save(any());
    }

    // L’approbation admin valide les pièces déposées et encore valables.
    @Test
    void acceptRequiredDocumentsForAdmin_validatesPendingDocs() {
        DogDocument vaccine = pendingDoc("VACCINATION", LocalDate.now().plusMonths(6));
        DogDocument insurance = pendingDoc("INSURANCE", LocalDate.now().plusMonths(6));
        when(documentRepository.findByDogId(5L)).thenReturn(List.of(vaccine, insurance));
        when(documentRepository.save(any(DogDocument.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(dogDossierService.acceptRequiredDocumentsForAdmin(5L)).isTrue();

        assertThat(vaccine.getStatus()).isEqualTo("VALIDATED");
        assertThat(insurance.getStatus()).isEqualTo("VALIDATED");
        verify(documentRepository).save(vaccine);
        verify(documentRepository).save(insurance);
    }

    // Autorise l’approbation même si un justificatif manque.
    @Test
    void acceptRequiredDocumentsForAdmin_allowsMissingInsurance() {
        DogDocument vaccine = pendingDoc("VACCINATION", LocalDate.now().plusMonths(6));
        when(documentRepository.findByDogId(5L)).thenReturn(List.of(vaccine));
        when(documentRepository.save(any(DogDocument.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(dogDossierService.acceptRequiredDocumentsForAdmin(5L)).isFalse();
        assertThat(vaccine.getStatus()).isEqualTo("VALIDATED");
    }

    // Expire le dossier si la réserve documentaire de huit jours est dépassée.
    @Test
    void refreshExpiry_expiresOverdueDocumentGrace() {
        Dog dog = dog(5L, "VALIDATED");
        dog.setOwnerId(1L);
        dog.setName("Donald");
        dog.setDocumentsDueAt(LocalDate.now().minusDays(1));
        when(documentRepository.findByDogId(5L)).thenReturn(List.of());
        when(dogRepository.save(dog)).thenReturn(dog);
        when(bookingRepository.findByDogId(5L)).thenReturn(List.of());

        dogDossierService.refreshExpiry(dog);

        assertThat(dog.getDossierStatus()).isEqualTo("EXPIRED");
        assertThat(dog.getDocumentsDueAt()).isNull();
        verify(notificationService).notifyDogDocumentGraceExpired(1L, "Donald");
    }

    // Refuse la réservation si vaccination ou assurance manque.
    @Test
    void assertBookable_rejectsMissingRequiredDocuments() {
        Dog dog = dog(5L, "VALIDATED");
        when(documentRepository.findByDogId(5L)).thenReturn(List.of());
        assertThatThrownBy(() -> dogDossierService.assertBookable(dog))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(rse.getReason()).contains("missing valid vaccination or insurance");
                });
    }

    // Lève la réserve dès que les deux justificatifs sont à jour.
    @Test
    void settleDocumentsAfterUpload_clearsDueDateWhenComplete() {
        Dog dog = dog(5L, "VALIDATED");
        dog.setDocumentsDueAt(LocalDate.now().plusDays(4));
        DogDocument vaccine = pendingDoc("VACCINATION", LocalDate.now().plusMonths(6));
        DogDocument insurance = pendingDoc("INSURANCE", LocalDate.now().plusMonths(6));
        when(documentRepository.findByDogId(5L)).thenReturn(List.of(vaccine, insurance));
        when(documentRepository.save(any(DogDocument.class))).thenAnswer(inv -> inv.getArgument(0));
        when(dogRepository.save(dog)).thenReturn(dog);

        dogDossierService.settleDocumentsAfterUpload(dog);

        assertThat(dog.getDocumentsDueAt()).isNull();
        verify(dogRepository).save(dog);
    }

    // Laisse la réserve ouverte tant qu’un justificatif manque.
    @Test
    void settleDocumentsAfterUpload_keepsDueDateWhenIncomplete() {
        Dog dog = dog(5L, "VALIDATED");
        LocalDate due = LocalDate.now().plusDays(4);
        dog.setDocumentsDueAt(due);
        when(documentRepository.findByDogId(5L)).thenReturn(List.of());

        dogDossierService.settleDocumentsAfterUpload(dog);

        assertThat(dog.getDocumentsDueAt()).isEqualTo(due);
        verify(dogRepository, never()).save(any());
    }

    // Compte les dossiers qui viennent d’expirer.
    @Test
    void expireOverdueDossiers_countsNewlyExpired() {
        Dog dog = dog(5L, "VALIDATED");
        dog.setOwnerId(1L);
        dog.setName("Donald");
        dog.setDocumentsDueAt(LocalDate.now().minusDays(1));
        when(dogRepository.findByDossierStatus("VALIDATED")).thenReturn(List.of(dog));
        when(documentRepository.findByDogId(5L)).thenReturn(List.of());
        when(dogRepository.save(dog)).thenReturn(dog);
        when(bookingRepository.findByDogId(5L)).thenReturn(List.of());

        assertThat(dogDossierService.expireOverdueDossiers()).isEqualTo(1);
        assertThat(dog.getDossierStatus()).isEqualTo("EXPIRED");
    }

    // Exige les deux types de documents obligatoires.
    @Test
    void hasValidRequiredDocuments_requiresBothTypes() {
        when(documentRepository.findByDogId(5L))
                .thenReturn(List.of(validatedDoc("VACCINATION", LocalDate.now().plusDays(10))));
        assertThat(dogDossierService.hasValidRequiredDocuments(5L)).isFalse();

        when(documentRepository.findByDogId(5L)).thenReturn(List.of(
                validatedDoc("VACCINATION", LocalDate.now().plusDays(10)),
                validatedDoc("INSURANCE", LocalDate.now().plusDays(10))));
        assertThat(dogDossierService.hasValidRequiredDocuments(5L)).isTrue();
    }

    private static Dog dog(long id, String status) {
        Dog dog = new Dog();
        setId(dog, id);
        dog.setDossierStatus(status);
        return dog;
    }

    private static DogDocument validatedDoc(String type, LocalDate expiresAt) {
        DogDocument doc = pendingDoc(type, expiresAt);
        doc.setStatus("VALIDATED");
        return doc;
    }

    private static DogDocument pendingDoc(String type, LocalDate expiresAt) {
        DogDocument doc = new DogDocument();
        doc.setDogId(5L);
        doc.setDocType(type);
        doc.setStorageKey("dogs/5/" + type.toLowerCase() + "-aaaaaaaaaaaaaaaa.pdf");
        doc.setExpiresAt(expiresAt);
        doc.setStatus("PENDING");
        return doc;
    }

    private static void setId(Object entity, long id) {
        try {
            var f = entity.getClass().getDeclaredField("id");
            f.setAccessible(true);
            f.set(entity, id);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
