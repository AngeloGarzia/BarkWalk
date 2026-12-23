package com.barkwalk.common;

import com.barkwalk.auth.AppPublicUrlProperties;
import com.barkwalk.user.domain.Profile;
import com.barkwalk.user.domain.User;
import com.barkwalk.user.repository.ProfileRepository;
import com.barkwalk.user.repository.UserRepository;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

// Notifications métier — Brevo API ou SMTP (R5 / R7 / R16 / rappels).
@Service
public class NotificationService {
    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final EmailSender emailSender;
    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final AppPublicUrlProperties appPublicUrlProperties;

    public NotificationService(
            EmailSender emailSender,
            UserRepository userRepository,
            ProfileRepository profileRepository,
            AppPublicUrlProperties appPublicUrlProperties) {
        this.emailSender = emailSender;
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.appPublicUrlProperties = appPublicUrlProperties;
    }

    public void notifyWalkCancelledByStaff(Long walkId, Long userId, String reason) {
        String email = emailOf(userId);
        String walkLabel = "n° " + walkId;
        emailSender.send(
                email,
                "Votre balade a été annulée — Bark & Walk",
                hello(userId)
                        + "\n\nNous sommes au regret de vous informer que votre réservation sur la balade "
                        + walkLabel
                        + " a été annulée."
                        + (reason != null && !reason.isBlank() ? " Motif : " + reason.trim() + "." : "")
                        + "\n\nSi un remboursement est prévu, il sera traité selon les conditions de Bark & Walk.\n\n"
                        + closing());
    }

    public void notifyWaitlistOffer(Long walkId, Long userId, Long entryId) {
        String email = emailOf(userId);
        emailSender.send(
                email,
                "Une place s'est libérée — Bark & Walk",
                hello(userId)
                        + "\n\nUne place s'est libérée sur la balade n° "
                        + walkId
                        + ". Votre demande en liste d'attente (n° "
                        + entryId
                        + ") peut désormais être confirmée.\n\n"
                        + "Nous vous invitons à répondre rapidement afin de conserver cette place.\n\n"
                        + publicUrl("/")
                        + "\n\n"
                        + closing());
    }

    public void notifyDocReminder(Long userId, String dogName, String docType, int daysLeft) {
        String email = emailOf(userId);
        String document = documentLabel(docType);
        String dog = dogName == null || dogName.isBlank() ? "votre chien" : dogName.trim();
        emailSender.send(
                email,
                "Document à renouveler sous " + daysLeft + " jour(s) — Bark & Walk",
                hello(userId)
                        + "\n\nLe "
                        + document
                        + " de "
                        + dog
                        + " expire dans "
                        + daysLeft
                        + " jour(s).\n\n"
                        + "Nous vous invitons à le renouveler depuis votre espace Mes chiens, "
                        + "afin de conserver un dossier à jour.\n\n"
                        + publicUrl("/dogs")
                        + "\n\n"
                        + closing());
    }

    public void notifyDocReminderSweep(int j30Days, int j7Days) {
        log.debug("Doc reminder sweep settings j30={} j7={}", j30Days, j7Days);
    }

    public void notifyWalkTomorrow(Long walkId, Long userId, String walkTitle) {
        String email = emailOf(userId);
        String title = walkTitle != null && !walkTitle.isBlank() ? "« " + walkTitle.trim() + " »" : "n° " + walkId;
        emailSender.send(
                email,
                "Rappel : votre balade a lieu demain — Bark & Walk",
                hello(userId)
                        + "\n\nNous vous rappelons que vous êtes inscrit à la balade "
                        + title
                        + ", prévue demain.\n\n"
                        + "Nous vous souhaitons une agréable promenade.\n\n"
                        + publicUrl("/catalog")
                        + "\n\n"
                        + closing());
    }

    public void notifyWalkTomorrow(Long walkId, Long userId) {
        notifyWalkTomorrow(walkId, userId, null);
    }

    /**
     * Confirme au maître la validation du chien. Si une date d'échéance est fournie,
     * la validation est accordée sous réserve de déposer les justificatifs sous huit jours.
     */
    public void notifyDogValidated(Long ownerId, String dogName, java.time.LocalDate documentsDueAt) {
        String email = emailOf(ownerId);
        String dog = dogName == null || dogName.isBlank() ? "votre chien" : dogName.trim();
        if (documentsDueAt == null) {
            emailSender.send(
                    email,
                    "Le dossier de " + dog + " a été validé — Bark & Walk",
                    hello(ownerId)
                            + "\n\nNous avons le plaisir de vous confirmer que le dossier de "
                            + dog
                            + " a été validé.\n\n"
                            + "Vous pouvez désormais inscrire "
                            + dog
                            + " aux balades depuis le catalogue.\n\n"
                            + publicUrl("/catalog")
                            + "\n\n"
                            + closing());
            return;
        }
        String due = documentsDueAt.format(
                java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.FRENCH));
        emailSender.send(
                email,
                "Le dossier de " + dog + " a été validé sous réserve — Bark & Walk",
                hello(ownerId)
                        + "\n\nNous avons le plaisir de vous confirmer que le dossier de "
                        + dog
                        + " a été validé.\n\n"
                        + "Cette validation est accordée sous réserve : vous disposez d'un délai de huit jours, "
                        + "jusqu'au "
                        + due
                        + ", pour déposer le justificatif de vaccination et l'attestation d'assurance RC "
                        + "depuis votre espace Mes chiens. Les inscriptions aux balades resteront indisponibles "
                        + "tant que ces documents n'auront pas été fournis.\n\n"
                        + publicUrl("/dogs")
                        + "\n\n"
                        + closing());
    }

    /** Informe le maître que la réserve documentaire de huit jours est échue. */
    public void notifyDogDocumentGraceExpired(Long ownerId, String dogName) {
        String email = emailOf(ownerId);
        String dog = dogName == null || dogName.isBlank() ? "votre chien" : dogName.trim();
        emailSender.send(
                email,
                "Délai documentaire échu pour " + dog + " — Bark & Walk",
                hello(ownerId)
                        + "\n\nLe délai de huit jours accordé pour fournir le justificatif de vaccination "
                        + "et l'attestation d'assurance RC de "
                        + dog
                        + " est arrivé à échéance.\n\n"
                        + "Le dossier a été suspendu. Vous pouvez déposer les documents depuis votre espace "
                        + "Mes chiens, puis mettre à jour la fiche pour une nouvelle validation.\n\n"
                        + publicUrl("/dogs")
                        + "\n\n"
                        + closing());
    }

    /** Informe le maître que le dossier de son chien est en cours d'examen. */
    public void notifyDogDossierInProgress(Long ownerId, String dogName) {
        String email = emailOf(ownerId);
        String dog = dogName == null || dogName.isBlank() ? "votre chien" : dogName.trim();
        emailSender.send(
                email,
                "Votre demande est en cours d'examen — Bark & Walk",
                hello(ownerId)
                        + "\n\nNous avons bien reçu le dossier de "
                        + dog
                        + ". Votre demande est en cours d'examen par notre équipe.\n\n"
                        + "Nous vous informerons dès qu'une décision aura été prise. "
                        + "Vous pouvez suivre l'avancement depuis votre espace Mes chiens.\n\n"
                        + publicUrl("/dogs")
                        + "\n\n"
                        + closing());
        notifyAdminsToReview(
                ownerId,
                "Un dossier chien attend votre examen — Bark & Walk",
                "Un nouveau dossier chien vient d'être soumis pour "
                        + dog
                        + ". Nous vous invitons à l'étudier dans l'espace Administration, "
                        + "afin de valider ou de demander les précisions nécessaires.");
    }

    /** Informe le membre que la mise à jour de son profil est en cours d'examen. */
    public void notifyProfileReviewInProgress(Long userId) {
        String email = emailOf(userId);
        emailSender.send(
                email,
                "Votre demande est en cours d'examen — Bark & Walk",
                hello(userId)
                        + "\n\nNous avons bien reçu la mise à jour de votre profil. "
                        + "Votre demande est en cours d'examen par notre équipe.\n\n"
                        + "Nous vous informerons dès qu'une décision aura été prise.\n\n"
                        + publicUrl("/profile")
                        + "\n\n"
                        + closing());
        notifyAdminsToReview(
                userId,
                "Un profil attend votre examen — Bark & Walk",
                "Une demande de validation de profil vient d'être déposée. "
                        + "Nous vous invitons à l'étudier dans l'espace Administration.");
    }

    private void notifyAdminsToReview(Long requesterId, String subject, String body) {
        List<User> admins = userRepository.findActiveByRole(Role.ADMIN);
        boolean hasOtherAdmin = admins.stream().anyMatch(admin -> !admin.getId().equals(requesterId));
        String adminLink = publicUrl("/admin");
        for (User admin : admins) {
            if (hasOtherAdmin && admin.getId().equals(requesterId)) {
                continue;
            }
            emailSender.send(
                    admin.getEmail(),
                    subject,
                    hello(admin.getId())
                            + "\n\n"
                            + body
                            + "\n\n"
                            + adminLink
                            + "\n\n"
                            + closing());
        }
    }

    private String hello(Long userId) {
        String firstName = firstNameOf(userId);
        if (firstName == null) {
            return "Bonjour,";
        }
        return "Bonjour " + firstName + ",";
    }

    private String firstNameOf(Long userId) {
        if (userId == null) {
            return null;
        }
        return profileRepository
                .findById(userId)
                .map(Profile::getFirstName)
                .filter(name -> name != null && !name.isBlank())
                .map(String::trim)
                .orElse(null);
    }

    private String emailOf(Long userId) {
        if (userId == null) {
            return null;
        }
        return userRepository.findById(userId).map(User::getEmail).orElse(null);
    }

    private String publicUrl(String path) {
        String base = appPublicUrlProperties.getPublicUrl();
        if (base == null || base.isBlank()) {
            base = "https://barkwalk.fr";
        }
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (path == null || path.isBlank() || "/".equals(path)) {
            return base + "/";
        }
        return path.startsWith("/") ? base + path : base + "/" + path;
    }

    private static String documentLabel(String docType) {
        if (docType == null) {
            return "document";
        }
        return switch (docType.trim().toUpperCase()) {
            case "VACCINATION", "RABIES" -> "carnet de vaccination";
            case "INSURANCE" -> "attestation d'assurance";
            case "IDENTIFICATION" -> "justificatif d'identification";
            case "OTHER" -> "document complémentaire";
            default -> "document";
        };
    }

    private static String closing() {
        return "Nous vous remercions de votre confiance.\n\nBien cordialement,\nL'équipe Bark & Walk\n";
    }
}
