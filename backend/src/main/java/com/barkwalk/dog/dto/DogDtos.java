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
            @NotBlank @Pattern(regexp = "SMALL|MEDIUM|LARGE") String sizeCategory,
            @Size(max = 50) String identificationNumber,
            @NotBlank @Pattern(regexp = "LOW|MEDIUM|HIGH") String energyLevel,
            @NotBlank @Pattern(regexp = "GOOD|AVERAGE|FRAGILE|UNKNOWN") String sociabilityDogs,
            @NotBlank @Pattern(regexp = "GOOD|AVERAGE|FRAGILE|UNKNOWN") String sociabilityHumans,
            @Pattern(regexp = "GOOD|AVERAGE|FRAGILE|UNKNOWN|LOW|MEDIUM|HIGH|NONE") String recallLevel,
            @Pattern(regexp = "GOOD|AVERAGE|FRAGILE|UNKNOWN|LOW|MEDIUM|HIGH|NONE") String leashPulling,
            @Size(max = 1000) String attentionNotes,
            @Pattern(regexp = "1|2") String dangerCategory
    ) {}

    public record PhotoResponse(Long id, String url, short sortOrder) {}

    public record DogResponse(
            Long id, String name, String breed, LocalDate birthDate, String sex, boolean sterilized,
            BigDecimal weightKg, String sizeCategory, String identificationNumber, String energyLevel,
            String sociabilityDogs, String sociabilityHumans, String recallLevel, String leashPulling,
            String attentionNotes, String dangerCategory, String dossierStatus, String refusalReason,
            Instant createdAt, List<PhotoResponse> photos
    ) {}

    public record DocumentRequest(
            @NotNull DocType docType, @NotBlank @Size(max = 120) String filename, LocalDate expiresAt) {}
    public record DocumentResponse(Long id, String docType, String signedUrl, String uploadUrl, LocalDate expiresAt, String status) {}
    public record RefuseRequest(@NotBlank String reason) {}
}
