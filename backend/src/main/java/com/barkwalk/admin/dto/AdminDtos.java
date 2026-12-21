package com.barkwalk.admin.dto;

import com.barkwalk.common.Role;
import com.barkwalk.payment.dto.PaymentDtos.PaymentResponse;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Set;

public final class AdminDtos {
    private AdminDtos() {}

    public record DashboardResponse(
            long users,
            long walks,
            long bookings,
            long memberships,
            int revenueCents,
            int commissionCents) {}

    public record PendingApprovalsResponse(long dogs, long profiles, long total) {}

    public record SettingResponse(String key, String value, String description, Instant updatedAt) {}

    public record SettingUpdateRequest(String value) {}

    public record FinanceResponse(List<PaymentResponse> payments) {}

    public record InvitationCreateRequest(
            @Email @NotBlank String email, @Size(max = 80) String firstName, @Size(max = 80) String lastName) {}

    public record InvitationResponse(
            Long id,
            String email,
            String firstName,
            String lastName,
            Instant expiresAt,
            Instant createdAt,
            String status) {}

    public record InvitationSendResponse(String email, String status) {}

    public record AdminUserResponse(
            Long id, String email, String firstName, String lastName, String pseudo, List<String> roles) {}

    public record UserRolesUpdateRequest(@NotEmpty Set<Role> roles) {}
}
