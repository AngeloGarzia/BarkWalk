package com.barkwalk.dog.web;

import com.barkwalk.dog.service.DogService;
import com.barkwalk.dog.dto.DogDtos.AdminPendingDogResponse;
import com.barkwalk.dog.dto.DogDtos.DogResponse;
import com.barkwalk.dog.dto.DogDtos.RefuseRequest;
import com.barkwalk.messaging.dto.MessagingDtos.ConversationResponse;
import com.barkwalk.messaging.service.MessagingService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.*;

// Validation administrative des dossiers chiens.
@RestController
@RequestMapping("/api/admin/dogs")
public class AdminDogController {
    private final DogService dogService;
    private final MessagingService messagingService;

    public AdminDogController(DogService dogService, MessagingService messagingService) {
        this.dogService = dogService;
        this.messagingService = messagingService;
    }

    @GetMapping("/pending")
    public List<AdminPendingDogResponse> pending() { return dogService.pending(); }

    @PostMapping("/{id}/validate")
    public DogResponse validate(@PathVariable Long id) { return dogService.validate(id); }

    @PostMapping("/{id}/refuse")
    public DogResponse refuse(@PathVariable Long id, @Valid @RequestBody RefuseRequest request) {
        return dogService.refuse(id, request.reason());
    }

    /** Ouvre (ou réutilise) la conversation admin ↔ maître pour ce dossier. */
    @PostMapping("/{id}/conversation")
    public ConversationResponse openConversation(@PathVariable Long id) {
        return messagingService.openDogReviewConversation(id);
    }
}
