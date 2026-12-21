package com.barkwalk.auth.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Set;
// Contrats JSON d'entrée et de sortie pour l'authentification.

public final class AuthDtos {
    private AuthDtos() {}

    public record RegisterRequest(
            @Email @NotBlank String email,
            @NotBlank @Size(min = 12, max = 72) String password,
            @NotBlank @Size(max = 80) String firstName,
            @NotBlank @Size(max = 80) String lastName,
            Long cityId,
            @AssertTrue boolean acceptTerms
    ) {}

    public record RegisterResponse(String message) {
        public static RegisterResponse neutral() {
            return new RegisterResponse("Vérifiez votre boîte mail");
        }
    }

    public record LoginRequest(@Email @NotBlank String email, @NotBlank String password) {}

    public record TokenResponse(String accessToken, String refreshToken, String tokenType, long expiresInMinutes, Set<String> roles) {}

    public record RefreshRequest(@NotBlank String refreshToken) {}

    public record MagicLinkRequest(@Email @NotBlank String email) {}

    public record VerifyEmailRequest(@NotBlank String token) {}

    public record ResendVerificationRequest(@Email @NotBlank String email) {}

    public record ForgotPasswordRequest(@Email @NotBlank String email) {}

    public record ResetPasswordRequest(
            @NotBlank String token, @NotBlank @Size(min = 12, max = 72) String password) {}

    public record MagicLoginRequest(@NotBlank String token) {}

    public record InvitationPreviewResponse(String email, String firstName, String lastName) {}

    public record AcceptInvitationRequest(
            @NotBlank String token,
            @NotBlank @Size(min = 12, max = 72) String password,
            @NotBlank @Size(max = 80) String firstName,
            @NotBlank @Size(max = 80) String lastName,
            @AssertTrue boolean acceptTerms) {}
}
