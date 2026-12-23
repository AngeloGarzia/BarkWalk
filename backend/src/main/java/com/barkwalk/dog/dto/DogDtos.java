package com.barkwalk.dog.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class DogDtos {
    private DogDtos() {}

    public record DogRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(max = 100) String breed,
            @ValidDogBirthDate LocalDate birthDate,
            @NotBlank @Pattern(regexp = "MALE|FEMALE") String sex,
            boolean sterilized,
            @DecimalMin("0.5") @DecimalMax("120") BigDecimal weightKg,
            @NotBlank @Pattern(regexp = "TINY|SMALL|MEDIUM|LARGE|GIANT") String sizeCategory,
            @Size(max = 50) String identificationNumber,
            @NotBlank @Pattern(regexp = "VERY_LOW|LOW|MEDIUM|HIGH|VERY_HIGH") String energyLevel,
            @NotBlank @Pattern(regexp = "EXCELLENT|GOOD|AVERAGE|FRAGILE|UNKNOWN") String sociabilityDogs,
            @NotBlank @Pattern(regexp = "EXCELLENT|GOOD|AVERAGE|FRAGILE|UNKNOWN") String sociabilityHumans,
            @Pattern(regexp = "EXCELLENT|GOOD|AVERAGE|FRAGILE|UNKNOWN|LOW|MEDIUM|HIGH|NONE") String recallLevel,
            @Pattern(regexp = "EXCELLENT|GOOD|AVERAGE|FRAGILE|UNKNOWN|LOW|MEDIUM|HIGH|NONE") String leashPulling,
            @Size(max = 1000) String attentionNotes,
            @Pattern(regexp = "1|2") String dangerCategory,
            /** Sticker 01–20 ; optionnel à la création (défaut 01). */
            @Size(max = 8) String avatarKey
    ) {}

    public record PhotoResponse(Long id, String url, short sortOrder) {}

    public record DogResponse(
            Long id, String name, String breed, LocalDate birthDate, String sex, boolean sterilized,
            BigDecimal weightKg, String sizeCategory, String identificationNumber, String energyLevel,
            String sociabilityDogs, String sociabilityHumans, String recallLevel, String leashPulling,
            String attentionNotes, String dangerCategory, String dossierStatus, String refusalReason,
            Instant createdAt, List<PhotoResponse> photos, String avatarKey, LocalDate documentsDueAt
    ) {}

    public record DocumentRequest(
            @NotNull DocType docType, @NotBlank @Size(max = 120) String filename, LocalDate expiresAt) {}
    public record DocumentResponse(Long id, String docType, String signedUrl, String uploadUrl, LocalDate expiresAt, String status) {}
    public record RefuseRequest(@NotBlank String reason) {}

    /** Fiche complète d’un chien en attente, avec le maître, pour la validation admin. */
    public record AdminPendingDogResponse(
            Long id, String name, String breed, LocalDate birthDate, String sex, boolean sterilized,
            BigDecimal weightKg, String sizeCategory, String identificationNumber, String energyLevel,
            String sociabilityDogs, String sociabilityHumans, String recallLevel, String leashPulling,
            String attentionNotes, String dangerCategory, String dossierStatus, String refusalReason,
            Instant createdAt, List<PhotoResponse> photos, String avatarKey,
            Long ownerUserId, String ownerFirstName, String ownerLastName, List<String> ownerRoles,
            List<DocumentResponse> documents
    ) {}
}
