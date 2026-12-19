package com.barkwalk.auth.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barkwalk.auth.AuthService;
import com.barkwalk.auth.dto.AuthDtos.ForgotPasswordRequest;
import com.barkwalk.auth.dto.AuthDtos.LoginRequest;
import com.barkwalk.auth.dto.AuthDtos.MagicLinkRequest;
import com.barkwalk.auth.dto.AuthDtos.MagicLoginRequest;
import com.barkwalk.auth.dto.AuthDtos.RefreshRequest;
import com.barkwalk.auth.dto.AuthDtos.RegisterRequest;
import com.barkwalk.auth.dto.AuthDtos.RegisterResponse;
import com.barkwalk.auth.dto.AuthDtos.ResendVerificationRequest;
import com.barkwalk.auth.dto.AuthDtos.ResetPasswordRequest;
import com.barkwalk.auth.dto.AuthDtos.TokenResponse;
import com.barkwalk.auth.dto.AuthDtos.VerifyEmailRequest;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    @Mock
    private AuthService authService;
    @Mock
    private HttpServletRequest httpServletRequest;

    @InjectMocks
    private AuthController authController;

    // Délègue à AuthService pour tous les endpoints.
    @Test
    void delegatesToAuthService() {
        TokenResponse tokens = new TokenResponse("a", "r", "Bearer", 15, Set.of("USER"));
        RegisterResponse registered = RegisterResponse.neutral();
        when(authService.register(any())).thenReturn(registered);
        when(httpServletRequest.getRemoteAddr()).thenReturn("127.0.0.1");
        when(authService.login(any(), any())).thenReturn(tokens);
        when(authService.refresh(any())).thenReturn(tokens);
        when(authService.magicLogin("magic")).thenReturn(tokens);

        assertThat(authController.register(
                        new RegisterRequest("a@b.c", "Secret12chars!", "A", "B", 1L, true)))
                .isEqualTo(registered);
        assertThat(authController.login(new LoginRequest("a@b.c", "Secret1!"), httpServletRequest))
                .isEqualTo(tokens);
        assertThat(authController.refresh(new RefreshRequest("raw"))).isEqualTo(tokens);
        authController.logout(new RefreshRequest("raw"));
        authController.magicLink(new MagicLinkRequest("a@b.c"));
        assertThat(authController.magicLogin(new MagicLoginRequest("magic"))).isEqualTo(tokens);
        authController.verifyEmailGet("tok");
        authController.verifyEmailPost(new VerifyEmailRequest("tok"));
        authController.resendVerification(new ResendVerificationRequest("a@b.c"));
        authController.forgotPassword(new ForgotPasswordRequest("a@b.c"));
        authController.resetPassword(new ResetPasswordRequest("tok", "Secret12chars!"));
        verify(authService).logout("raw");
        verify(authService).requestMagicLink("a@b.c");
        verify(authService, times(2)).verifyEmail("tok");
        verify(authService).resendVerification("a@b.c");
        verify(authService).forgotPassword("a@b.c");
        verify(authService).resetPassword("tok", "Secret12chars!");
    }
}
