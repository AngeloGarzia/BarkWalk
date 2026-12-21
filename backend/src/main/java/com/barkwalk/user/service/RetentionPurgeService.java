package com.barkwalk.user.service;

import com.barkwalk.admin.domain.Setting;
import com.barkwalk.admin.repository.SettingRepository;
import com.barkwalk.common.AuditLog;
import com.barkwalk.common.AuditLogRepository;
import com.barkwalk.common.EmailSender;
import com.barkwalk.storage.StorageService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

// Purge RGPD : comptes inactifs, messages expirés, documents de chiens restants.
@Service
public class RetentionPurgeService {
    private static final Logger log = LoggerFactory.getLogger(RetentionPurgeService.class);
    private static final int BATCH = 200;
    private static final int DEFAULT_INACTIVE_DAYS = 1095;
    private static final int DEFAULT_MESSAGES_DAYS = 730;
    private static final int DEFAULT_DOG_DOCS_DAYS = 365;
    private static final int WARNING_DAYS_BEFORE = 30;

    @PersistenceContext
    private EntityManager entityManager;

    private final SettingRepository settingRepository;
    private final AccountDeletionService accountDeletionService;
    private final EmailSender emailSender;
    private final StorageService storageService;
    private final AuditLogRepository auditLogRepository;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public RetentionPurgeService(
            SettingRepository settingRepository,
            AccountDeletionService accountDeletionService,
            EmailSender emailSender,
            StorageService storageService,
            AuditLogRepository auditLogRepository,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.settingRepository = settingRepository;
        this.accountDeletionService = accountDeletionService;
        this.emailSender = emailSender;
        this.storageService = storageService;
        this.auditLogRepository = auditLogRepository;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public PurgeCounts purge() {
        Instant now = clock.instant();
        int inactiveDays = settingDays("retention_inactive_account_days", DEFAULT_INACTIVE_DAYS);
        int messageDays = settingDays("retention_messages_days", DEFAULT_MESSAGES_DAYS);
        int dogDocDays = settingDays("retention_dog_documents_days_after_delete", DEFAULT_DOG_DOCS_DAYS);

        int warnings = sendInactivityWarnings(now, inactiveDays);
        int accounts = anonymizeInactiveAccounts(now, inactiveDays);
        int messages = purgeOldMessages(now, messageDays);
        int conversations = purgeEmptyConversations();
        int dogDocs = purgeLeftoverDogDocuments(now, dogDocDays);

        PurgeCounts counts = new PurgeCounts(warnings, accounts, messages, conversations, dogDocs);
        writeAudit(counts);
        log.info(
                "Retention purge: warnings={} accounts={} messages={} conversations={} dogDocuments={}",
                counts.warningsSent(),
                counts.accountsAnonymized(),
                counts.messagesDeleted(),
                counts.conversationsDeleted(),
                counts.dogDocumentsDeleted());
        return counts;
    }

    private int sendInactivityWarnings(Instant now, int inactiveDays) {
        if (inactiveDays <= WARNING_DAYS_BEFORE) {
            return 0;
        }
        Instant warnBefore = now.minus(inactiveDays - WARNING_DAYS_BEFORE, ChronoUnit.DAYS);
        Instant purgeBefore = now.minus(inactiveDays, ChronoUnit.DAYS);
        int sent = 0;
        long afterId = 0;
        while (true) {
            List<Object[]> batch = fetchWarningCandidates(afterId, warnBefore, purgeBefore);
            if (batch.isEmpty()) {
                break;
            }
            for (Object[] row : batch) {
                long userId = ((Number) row[0]).longValue();
                afterId = userId;
                String email = row[1] == null ? null : row[1].toString();
                if (hasUpcomingActivity(userId, now)) {
                    continue;
                }
                if (email == null || email.isBlank()) {
                    continue;
                }
                try {
                    emailSender.send(
                            email,
                            "Votre compte sera anonymisé dans 30 jours — Bark & Walk",
                            "Bonjour,\n\n"
                                    + "Faute de connexion depuis une longue période, votre compte Bark & Walk "
                                    + "sera anonymisé dans 30 jours.\n\n"
                                    + "Pour le conserver, il vous suffit de vous reconnecter.\n\n"
                                    + "Nous vous remercions de votre confiance.\n\n"
                                    + "Bien cordialement,\nL'équipe Bark & Walk\n");
                    markWarningSent(userId, now);
                    sent++;
                } catch (RuntimeException ex) {
                    log.warn("Retention warning skipped for one account");
                }
            }
            if (batch.size() < BATCH) {
                break;
            }
        }
        return sent;
    }

    private int anonymizeInactiveAccounts(Instant now, int inactiveDays) {
        Instant cutoff = now.minus(inactiveDays, ChronoUnit.DAYS);
        int anonymized = 0;
        long afterId = 0;
        while (true) {
            List<Long> ids = fetchInactiveAccountIds(afterId, cutoff);
            if (ids.isEmpty()) {
                break;
            }
            for (Long userId : ids) {
                afterId = userId;
                try {
                    accountDeletionService.anonymizeAccount(userId);
                    anonymized++;
                } catch (ResponseStatusException ex) {
                    if (ex.getStatusCode() != HttpStatus.CONFLICT) {
                        throw ex;
                    }
                }
            }
            if (ids.size() < BATCH) {
                break;
            }
        }
        return anonymized;
    }

    private int purgeOldMessages(Instant now, int messageDays) {
        Instant cutoff = now.minus(messageDays, ChronoUnit.DAYS);
        int deleted = 0;
        while (true) {
            Integer batch = transactionTemplate.execute(status -> deleteMessageBatch(cutoff));
            int n = batch == null ? 0 : batch;
            deleted += n;
            if (n < BATCH) {
                break;
            }
        }
        return deleted;
    }

    private int purgeEmptyConversations() {
        int deleted = 0;
        while (true) {
            Integer batch = transactionTemplate.execute(status -> deleteEmptyConversationBatch());
            int n = batch == null ? 0 : batch;
            deleted += n;
            if (n < BATCH) {
                break;
            }
        }
        return deleted;
    }

    private int purgeLeftoverDogDocuments(Instant now, int daysAfterDelete) {
        Instant cutoff = now.minus(daysAfterDelete, ChronoUnit.DAYS);
        int deleted = 0;
        while (true) {
            Integer batch = transactionTemplate.execute(status -> deleteDogDocumentBatch(cutoff));
            int n = batch == null ? 0 : batch;
            deleted += n;
            if (n < BATCH) {
                break;
            }
        }
        return deleted;
    }

    @SuppressWarnings("unchecked")
    private List<Object[]> fetchWarningCandidates(long afterId, Instant warnBefore, Instant purgeBefore) {
        return transactionTemplate.execute(status -> entityManager
                .createNativeQuery(
                        """
                        SELECT id, email FROM users
                        WHERE deleted = FALSE
                          AND id > :afterId
                          AND inactivity_warning_sent_at IS NULL
                          AND COALESCE(last_login_at, created_at) <= :warnBefore
                          AND COALESCE(last_login_at, created_at) > :purgeBefore
                        ORDER BY id
                        LIMIT :batch
                        """)
                .setParameter("afterId", afterId)
                .setParameter("warnBefore", Timestamp.from(warnBefore))
                .setParameter("purgeBefore", Timestamp.from(purgeBefore))
                .setParameter("batch", BATCH)
                .getResultList());
    }

    @SuppressWarnings("unchecked")
    private List<Long> fetchInactiveAccountIds(long afterId, Instant cutoff) {
        List<Object> rows = transactionTemplate.execute(status -> entityManager
                .createNativeQuery(
                        """
                        SELECT id FROM users
                        WHERE deleted = FALSE
                          AND id > :afterId
                          AND COALESCE(last_login_at, created_at) <= :cutoff
                        ORDER BY id
                        LIMIT :batch
                        """)
                .setParameter("afterId", afterId)
                .setParameter("cutoff", Timestamp.from(cutoff))
                .setParameter("batch", BATCH)
                .getResultList());
        List<Long> ids = new ArrayList<>();
        if (rows != null) {
            for (Object row : rows) {
                ids.add(((Number) row).longValue());
            }
        }
        return ids;
    }

    private boolean hasUpcomingActivity(long userId, Instant now) {
        Number upcoming = (Number) entityManager
                .createNativeQuery(
                        """
                        SELECT COUNT(*) FROM bookings b
                        JOIN walks w ON w.id = b.walk_id
                        WHERE b.user_id = :id
                          AND b.status = 'CONFIRMED'
                          AND w.starts_at > :now
                        """)
                .setParameter("id", userId)
                .setParameter("now", Timestamp.from(now))
                .getSingleResult();
        return upcoming != null && upcoming.longValue() > 0;
    }

    private void markWarningSent(long userId, Instant now) {
        transactionTemplate.executeWithoutResult(status -> entityManager
                .createNativeQuery("UPDATE users SET inactivity_warning_sent_at = :now WHERE id = :id")
                .setParameter("now", Timestamp.from(now))
                .setParameter("id", userId)
                .executeUpdate());
    }

    @SuppressWarnings("unchecked")
    private int deleteMessageBatch(Instant cutoff) {
        List<Object[]> rows = entityManager
                .createNativeQuery(
                        """
                        SELECT id, photo_key FROM messages
                        WHERE created_at <= :cutoff
                        ORDER BY id
                        LIMIT :batch
                        """)
                .setParameter("cutoff", Timestamp.from(cutoff))
                .setParameter("batch", BATCH)
                .getResultList();
        if (rows.isEmpty()) {
            return 0;
        }
        List<Long> ids = new ArrayList<>();
        for (Object[] row : rows) {
            ids.add(((Number) row[0]).longValue());
            if (row[1] != null && !row[1].toString().isBlank()) {
                storageService.deleteObject(row[1].toString());
            }
        }
        for (Long id : ids) {
            entityManager
                    .createNativeQuery("DELETE FROM messages WHERE id = :id")
                    .setParameter("id", id)
                    .executeUpdate();
        }
        return ids.size();
    }

    @SuppressWarnings("unchecked")
    private int deleteEmptyConversationBatch() {
        List<Object> rows = entityManager
                .createNativeQuery(
                        """
                        SELECT c.id FROM conversations c
                        WHERE NOT EXISTS (SELECT 1 FROM messages m WHERE m.conversation_id = c.id)
                        ORDER BY c.id
                        LIMIT :batch
                        """)
                .setParameter("batch", BATCH)
                .getResultList();
        if (rows.isEmpty()) {
            return 0;
        }
        List<Long> ids = new ArrayList<>();
        for (Object row : rows) {
            ids.add(((Number) row).longValue());
        }
        for (Long id : ids) {
            entityManager
                    .createNativeQuery("DELETE FROM conversations WHERE id = :id")
                    .setParameter("id", id)
                    .executeUpdate();
        }
        return ids.size();
    }

    @SuppressWarnings("unchecked")
    private int deleteDogDocumentBatch(Instant cutoff) {
        List<Object[]> rows = entityManager
                .createNativeQuery(
                        """
                        SELECT doc.id, doc.storage_key
                        FROM dog_documents doc
                        JOIN dogs d ON d.id = doc.dog_id
                        JOIN users u ON u.id = d.owner_id
                        WHERE u.deleted = TRUE
                          AND u.anonymized_at IS NOT NULL
                          AND u.anonymized_at <= :cutoff
                        ORDER BY doc.id
                        LIMIT :batch
                        """)
                .setParameter("cutoff", Timestamp.from(cutoff))
                .setParameter("batch", BATCH)
                .getResultList();
        if (rows.isEmpty()) {
            return 0;
        }
        List<Long> ids = new ArrayList<>();
        for (Object[] row : rows) {
            ids.add(((Number) row[0]).longValue());
            if (row[1] != null && !row[1].toString().isBlank()) {
                storageService.deleteObject(row[1].toString());
            }
        }
        for (Long id : ids) {
            entityManager
                    .createNativeQuery("DELETE FROM dog_documents WHERE id = :id")
                    .setParameter("id", id)
                    .executeUpdate();
        }
        return ids.size();
    }

    private int settingDays(String key, int fallback) {
        return settingRepository
                .findById(key)
                .map(Setting::getValue)
                .map(value -> {
                    try {
                        return Integer.parseInt(value.trim());
                    } catch (NumberFormatException ex) {
                        return fallback;
                    }
                })
                .orElse(fallback);
    }

    private void writeAudit(PurgeCounts counts) {
        transactionTemplate.executeWithoutResult(status -> {
            AuditLog entry = new AuditLog();
            entry.setAction("RETENTION_PURGE");
            entry.setEntityType("retention");
            entry.setDetails(
                    "warnings=" + counts.warningsSent()
                            + " accounts=" + counts.accountsAnonymized()
                            + " messages=" + counts.messagesDeleted()
                            + " conversations=" + counts.conversationsDeleted()
                            + " dogDocuments=" + counts.dogDocumentsDeleted());
            auditLogRepository.save(entry);
        });
    }

    public record PurgeCounts(
            int warningsSent,
            int accountsAnonymized,
            int messagesDeleted,
            int conversationsDeleted,
            int dogDocumentsDeleted) {}
}
