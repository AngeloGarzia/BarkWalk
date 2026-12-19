package com.barkwalk.user.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

// Export RGPD : uniquement les données du compte authentifié.
public final class PersonalDataExportDtos {
    private PersonalDataExportDtos() {}

    public record PersonalDataExport(
            AccountExport account,
            ProfileExport profile,
            List<DogExport> dogs,
            WalkerExport walker,
            List<BookingExport> bookings,
            List<WaitlistExport> waitlist,
            List<AttendanceExport> attendances,
            List<MessageExport> messages,
            List<ReviewExport> reviews,
            List<RatingExport> ratings,
            List<ReportExport> reports,
            List<WalkPhotoExport> walkPhotos) {}

    public record AccountExport(
            String email, Instant createdAt, Instant updatedAt, Instant termsAcceptedAt, String termsVersion) {}

    public record ProfileExport(
            String firstName,
            String lastName,
            String pseudo,
            String phone,
            String bio,
            Long cityId,
            String photoPath,
            List<String> photoPaths) {}

    public record DogExport(
            Long id,
            String name,
            String breed,
            LocalDate birthDate,
            String sex,
            boolean sterilized,
            String sizeCategory,
            String identificationNumber,
            String photoPath,
            List<String> photoPaths,
            String dossierStatus,
            List<DogDocumentExport> documents) {}

    public record DogDocumentExport(String docType, LocalDate expiresAt, String status) {}

    public record WalkerExport(
            String walkerType, String status, String bio, String siret, LocalDate rcProExpiresAt) {}

    public record BookingExport(
            Long id, Long walkId, Long dogId, String status, boolean trial, Instant createdAt, Instant confirmedAt) {}

    public record WaitlistExport(Long id, Long walkId, Long dogId, String status, int position, Instant createdAt) {}

    public record AttendanceExport(
            Long bookingId, String departureStatus, Instant departureAt, String returnStatus, Instant returnAt) {}

    public record MessageExport(Long conversationId, String counterpartPseudo, String body, Instant createdAt) {}

    public record ReviewExport(Long walkId, int rating, String comment, Instant createdAt) {}

    public record RatingExport(Long walkId, int rating, String comment, Instant createdAt) {}

    public record ReportExport(String targetType, Long targetId, String reason, String status, Instant createdAt) {}

    public record WalkPhotoExport(Long walkId, String kind, String caption, String path, Instant createdAt) {}
}
