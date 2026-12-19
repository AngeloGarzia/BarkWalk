package com.barkwalk.auth;

import com.barkwalk.user.domain.User;
import com.barkwalk.user.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

// Bloque les actions sensibles tant que l'e-mail n'est pas vérifié.
@Service
public class EmailVerificationService {
    private final UserRepository userRepository;

    public EmailVerificationService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public void requireVerified(Long userId) {
        User user = userRepository
                .findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Utilisateur introuvable"));
        if (!user.isEmailVerified()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Email non vérifié");
        }
    }
}
