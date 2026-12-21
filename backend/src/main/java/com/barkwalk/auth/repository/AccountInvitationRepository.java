package com.barkwalk.auth.repository;

import com.barkwalk.auth.domain.AccountInvitation;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountInvitationRepository extends JpaRepository<AccountInvitation, Long> {
    Optional<AccountInvitation> findByTokenHash(String tokenHash);

    List<AccountInvitation> findByAcceptedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
            Instant now);

    List<AccountInvitation> findByEmailIgnoreCaseAndAcceptedAtIsNullAndRevokedAtIsNull(String email);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE AccountInvitation i
            SET i.acceptedAt = :now
            WHERE i.tokenHash = :hash
              AND i.acceptedAt IS NULL
              AND i.revokedAt IS NULL
              AND i.expiresAt > :now
            """)
    int consumeIfValid(@Param("hash") String hash, @Param("now") Instant now);
}
