package com.barkwalk.auth.repository;

import com.barkwalk.auth.domain.AuthToken;
import com.barkwalk.auth.domain.AuthTokenType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuthTokenRepository extends JpaRepository<AuthToken, Long> {
    Optional<AuthToken> findByTokenHash(String tokenHash);

    List<AuthToken> findByUserIdAndTypeAndUsedAtIsNull(Long userId, AuthTokenType type);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE AuthToken t
            SET t.usedAt = :now
            WHERE t.tokenHash = :hash
              AND t.type = :type
              AND t.usedAt IS NULL
              AND t.expiresAt > :now
            """)
    int consumeIfValid(@Param("hash") String hash, @Param("type") AuthTokenType type, @Param("now") Instant now);
}
