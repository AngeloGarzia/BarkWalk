package com.barkwalk.admin.web;

import com.barkwalk.admin.dto.AdminDtos.InvitationCreateRequest;
import com.barkwalk.admin.dto.AdminDtos.InvitationResponse;
import com.barkwalk.admin.dto.AdminDtos.InvitationSendResponse;
import com.barkwalk.auth.InvitationService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/invitations")
@PreAuthorize("hasRole('ADMIN')")
public class AdminInvitationController {
    private final InvitationService invitationService;

    public AdminInvitationController(InvitationService invitationService) {
        this.invitationService = invitationService;
    }

    @GetMapping
    public List<InvitationResponse> list() {
        return invitationService.listPending();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public InvitationSendResponse create(@Valid @RequestBody InvitationCreateRequest request) {
        return invitationService.send(request);
    }

    @PostMapping("/{id}/resend")
    public InvitationSendResponse resend(@PathVariable Long id) {
        return invitationService.resend(id);
    }

    @PostMapping("/{id}/revoke")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable Long id) {
        invitationService.revoke(id);
    }
}
