package com.barkwalk.messaging.repository;

import com.barkwalk.messaging.domain.Message;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

// Messages d'une conversation.
public interface MessageRepository extends JpaRepository<Message, Long> {
    List<Message> findByConversationIdOrderByCreatedAtAsc(Long conversationId);

    Optional<Message> findFirstByConversationIdOrderByCreatedAtDesc(Long conversationId);

    long countBySenderIdAndCreatedAtAfter(Long senderId, Instant after);

    long countByConversationId(Long conversationId);

    long countByConversationIdAndCreatedAtAfter(Long conversationId, Instant since);

    List<Message> findBySenderIdOrderByCreatedAtAsc(Long senderId);
}
