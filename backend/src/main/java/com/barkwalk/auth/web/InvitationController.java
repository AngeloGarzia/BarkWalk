package com.barkwalk.auth.web;

import com.barkwalk.auth.InvitationService;
import com.barkwalk.auth.dto.AuthDtos.AcceptInvitationRequest;
import com.barkwalk.auth.dto.AuthDtos.InvitationPreviewResponse;
import com.barkwalk.auth.dto.AuthDtos.TokenResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// Acceptation publique d'une invitation à créer un compte.
@RestController
@RequestMapping("/api/auth/invitations")
public class InvitationController {
    private final InvitationService invitationService;

    public InvitationController(InvitationService invitationService) {
        this.invitationService = invitationService;
    }

    @GetMapping
    public InvitationPreviewResponse preview(@RequestParam String token) {
        return invitationService.preview(token);
    }

    @PostMapping("/accept")
    public TokenResponse accept(@Valid @RequestBody AcceptInvitationRequest request) {
        return invitationService.accept(request);
    }
}
