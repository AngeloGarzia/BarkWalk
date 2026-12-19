package com.barkwalk.user.service;

import com.barkwalk.booking.service.WaitlistService;
import com.barkwalk.common.SecurityUtils;
import com.barkwalk.storage.StorageService;
import com.barkwalk.storage.StorageTx;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

// Suppression / anonymisation RGPD du compte connecté (avis & messages → « Membre supprimé » à l'affichage).
@Service
public class AccountDeletionService {
    @PersistenceContext
    private EntityManager entityManager;

    private final StorageService storageService;
    private final WaitlistService waitlistService;

    public AccountDeletionService(StorageService storageService, WaitlistService waitlistService) {
        this.storageService = storageService;
        this.waitlistService = waitlistService;
    }

    @Transactional
    public void deleteMyAccount() {
        anonymizeAccount(SecurityUtils.currentUserId());
    }

    // Même logique que la suppression volontaire : contrôles, anonymisation SQL, fichiers.
    @Transactional
    public void anonymizeAccount(Long userId) {
        Number upcoming = (Number) entityManager.createNativeQuery(
                        """
                        SELECT COUNT(*) FROM bookings b
                        JOIN walks w ON w.id = b.walk_id
                        WHERE b.user_id = :id
                          AND b.status = 'CONFIRMED'
                          AND w.starts_at > NOW()
                        """)
                .setParameter("id", userId)
                .getSingleResult();
        if (upcoming != null && upcoming.longValue() > 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Impossible de supprimer le compte : une réservation confirmée est à venir. Annulez-la d'abord.");
        }

        Number upcomingWalks = (Number) entityManager.createNativeQuery(
                        """
                        SELECT COUNT(*) FROM walks w
                        LEFT JOIN walker_profiles wp ON wp.id = w.walker_id
                        WHERE w.status = 'PUBLISHED'
                          AND w.starts_at > NOW()
                          AND w.started_at IS NULL
                          AND (w.organizer_user_id = :id OR wp.user_id = :id)
                        """)
                .setParameter("id", userId)
                .getSingleResult();
        if (upcomingWalks != null && upcomingWalks.longValue() > 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Annulez ou transférez vos balades à venir d'abord");
        }

        Number inProgressWalks = (Number) entityManager.createNativeQuery(
                        """
                        SELECT COUNT(*) FROM walks w
                        LEFT JOIN walker_profiles wp ON wp.id = w.walker_id
                        WHERE w.status = 'IN_PROGRESS'
                          AND (w.organizer_user_id = :id OR wp.user_id = :id)
                        """)
                .setParameter("id", userId)
                .getSingleResult();
        if (inProgressWalks != null && inProgressWalks.longValue() > 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Une balade est en cours. Terminez-la avant de supprimer le compte.");
        }

        Set<String> keysToDelete = collectStorageKeys(userId);

        waitlistService.cancelActiveForUser(userId);

        entityManager.createNativeQuery("SELECT barkwalk_anonymize_user(:id)")
                .setParameter("id", userId)
                .getSingleResult();

        for (String key : keysToDelete) {
            StorageTx.deleteAfterCommit(storageService, key);
        }
    }

    private Set<String> collectStorageKeys(Long userId) {
        Set<String> keys = new LinkedHashSet<>();
        addKeys(keys, queryStrings("SELECT photo_key FROM profiles WHERE user_id = :id", userId));
        addKeys(keys, queryStrings("SELECT storage_key FROM profile_photos WHERE user_id = :id", userId));
        addKeys(keys, queryStrings("SELECT photo_key FROM dogs WHERE owner_id = :id", userId));
        addKeys(
                keys,
                queryStrings(
                        """
                        SELECT p.storage_key FROM dog_photos p
                        JOIN dogs d ON d.id = p.dog_id
                        WHERE d.owner_id = :id
                        """,
                        userId));
        addKeys(
                keys,
                queryStrings(
                        """
                        SELECT doc.storage_key FROM dog_documents doc
                        JOIN dogs d ON d.id = doc.dog_id
                        WHERE d.owner_id = :id
                        """,
                        userId));
        addKeys(keys, queryStrings("SELECT diploma_key FROM walker_profiles WHERE user_id = :id", userId));
        addKeys(keys, queryStrings("SELECT rc_pro_key FROM walker_profiles WHERE user_id = :id", userId));
        addKeys(
                keys,
                queryStrings(
                        """
                        SELECT wd.storage_key FROM walker_documents wd
                        JOIN walker_profiles wp ON wp.id = wd.walker_id
                        WHERE wp.user_id = :id
                        """,
                        userId));
        addKeys(
                keys,
                queryStrings(
                        """
                        SELECT storage_key FROM walk_photos
                        WHERE uploaded_by = :id AND kind = 'GALLERY'
                        """,
                        userId));
        addKeys(
                keys,
                queryStrings(
                        """
                        SELECT p.storage_key FROM walk_photos p
                        JOIN walks w ON w.id = p.walk_id
                        WHERE p.kind = 'PROMO' AND w.organizer_user_id = :id
                        """,
                        userId));
        addKeys(
                keys,
                queryStrings(
                        """
                        SELECT p.storage_key FROM walk_photos p
                        JOIN walks w ON w.id = p.walk_id
                        JOIN walker_profiles wp ON wp.id = w.walker_id
                        WHERE p.kind = 'PROMO' AND wp.user_id = :id
                        """,
                        userId));
        return keys;
    }

    @SuppressWarnings("unchecked")
    private List<String> queryStrings(String sql, Long userId) {
        List<Object> rows = entityManager.createNativeQuery(sql).setParameter("id", userId).getResultList();
        List<String> values = new ArrayList<>();
        for (Object row : rows) {
            if (row != null) {
                values.add(row.toString());
            }
        }
        return values;
    }

    private static void addKeys(Set<String> keys, List<String> values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                keys.add(value);
            }
        }
    }
}
