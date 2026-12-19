package com.barkwalk.auth.repository;

import com.barkwalk.auth.domain.AuthToken;
import com.barkwalk.auth.domain.AuthTokenType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuthTokenRepository extends JpaRepository<AuthToken, Long> {
    Optional<AuthToken> findByTokenHash(String tokenHash);

    List<AuthToken> findByUserIdAndTypeAndUsedAtIsNull(Long userId, AuthTokenType type);
}
