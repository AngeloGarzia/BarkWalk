package com.barkwalk.dog.service;

import com.barkwalk.common.AuditService;
import com.barkwalk.common.NotificationService;
import com.barkwalk.common.Role;
import com.barkwalk.common.SecurityUtils;
import com.barkwalk.dog.domain.Dog;
import com.barkwalk.dog.domain.DogDocument;
import com.barkwalk.dog.domain.DogPhoto;
import com.barkwalk.dog.dto.DogDtos.AdminPendingDogResponse;
import com.barkwalk.dog.dto.DogDtos.DogRequest;
import com.barkwalk.dog.dto.DogDtos.DogResponse;
import com.barkwalk.dog.dto.DogDtos.DocumentRequest;
import com.barkwalk.dog.dto.DogDtos.DocumentResponse;
import com.barkwalk.dog.dto.DogDtos.PhotoResponse;
import com.barkwalk.dog.repository.DogDocumentRepository;
import com.barkwalk.dog.repository.DogPhotoRepository;
import com.barkwalk.dog.repository.DogRepository;
import com.barkwalk.messaging.service.MessagingService;
import com.barkwalk.storage.StorageService;
import com.barkwalk.storage.StorageTx;
import com.barkwalk.storage.StoredImage;
import com.barkwalk.user.domain.Profile;
import com.barkwalk.user.domain.User;
import com.barkwalk.user.repository.ProfileRepository;
import com.barkwalk.user.repository.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

// CRUD chiens, photos (1–3) et pièces du dossier (propriétaire uniquement).
@Service
public class DogService {
    private static final int MAX_PHOTOS = 3;

    /** Champs identité / sécurité / matching balades : modification → revalidation admin. */
    private static final String SENSITIVE_EDIT_AUDIT = "DOG_SENSITIVE_EDIT";

    private final DogRepository dogRepository;
    private final DogDocumentRepository documentRepository;
    private final DogPhotoRepository photoRepository;
    private final StorageService storageService;
    private final AuditService auditService;
    private final DogDossierService dogDossierService;
    private final ProfileRepository profileRepository;
    private final UserRepository userRepository;
    private final MessagingService messagingService;
    private final NotificationService notificationService;

    public DogService(
            DogRepository dogRepository,
            DogDocumentRepository documentRepository,
            DogPhotoRepository photoRepository,
            StorageService storageService,
            AuditService auditService,
            DogDossierService dogDossierService,
            ProfileRepository profileRepository,
            UserRepository userRepository,
            MessagingService messagingService,
            NotificationService notificationService) {
        this.dogRepository = dogRepository;
        this.documentRepository = documentRepository;
        this.photoRepository = photoRepository;
        this.storageService = storageService;
        this.auditService = auditService;
        this.dogDossierService = dogDossierService;
        this.profileRepository = profileRepository;
        this.userRepository = userRepository;
        this.messagingService = messagingService;
        this.notificationService = notificationService;
    }

    @Transactional(readOnly = true)
    public List<DogResponse> myDogs() {
        return dogRepository.findByOwnerIdOrderByNameAsc(SecurityUtils.currentUserId()).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public DogResponse create(DogRequest request) {
        Dog dog = new Dog();
        dog.setOwnerId(SecurityUtils.currentUserId());
        apply(dog, request);
        dog.setDossierStatus("DRAFT");
        return toResponse(dogRepository.save(dog));
    }

    @Transactional
    public DogResponse update(Long id, DogRequest request) {
        Dog dog = owned(id);
        boolean wasValidated = "VALIDATED".equals(dog.getDossierStatus());
        boolean sensitiveChanged = sensitiveFieldsChanged(dog, request);
        apply(dog, request);
        dog.setUpdatedAt(Instant.now());
        if (wasValidated && sensitiveChanged) {
            // Profil déjà validé : champs sensibles → repasse en file d’attente admin.
            dog.setDossierStatus("PENDING");
            dog.setRefusalReason(null);
            dog.setDocumentsDueAt(null);
            auditService.log(
                    SecurityUtils.currentUserId(),
                    SENSITIVE_EDIT_AUDIT,
                    "DOG",
                    id,
                    "Modification sensible — revalidation requise");
            notificationService.notifyDogDossierInProgress(dog.getOwnerId(), dog.getName());
        } else if (!wasValidated) {
            dog.setDossierStatus("DRAFT");
        }
        return toResponse(dog);
    }

    @Transactional
    public void delete(Long id) {
        Dog dog = owned(id);
        List<String> keys = photoRepository.findByDogIdOrderBySortOrderAsc(id).stream()
                .map(DogPhoto::getStorageKey)
                .toList();
        photoRepository.deleteByDogId(id);
        messagingService.closeDogReviewConversations(id);
        dogRepository.delete(dog);
        for (String key : keys) {
            StorageTx.deleteAfterCommit(storageService, key);
        }
    }

    @Transactional
    public DogResponse submit(Long id) {
        Dog dog = owned(id);
        boolean alreadyPending = "PENDING".equals(dog.getDossierStatus());
        dog.setDossierStatus("PENDING");
        dog.setUpdatedAt(Instant.now());
        if (!alreadyPending) {
            notificationService.notifyDogDossierInProgress(dog.getOwnerId(), dog.getName());
        }
        return toResponse(dog);
    }

    @Transactional(readOnly = true)
    public List<AdminPendingDogResponse> pending() {
        requireAdmin();
        return dogRepository.findByDossierStatus("PENDING").stream().map(this::toPendingResponse).toList();
    }

    @Transactional
    public DogResponse validate(Long id) {
        requireAdmin();
        Dog dog = dogRepository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        // L’admin peut approuver sans justificatifs : les pièces présentes sont validées,
        // sinon une réserve de huit jours est ouverte et le maître en est informé.
        boolean documentsComplete = dogDossierService.acceptRequiredDocumentsForAdmin(id);
        dog.setDossierStatus("VALIDATED");
        dog.setRefusalReason(null);
        LocalDate documentsDueAt = documentsComplete ? null : dogDossierService.documentGraceDueDate();
        dog.setDocumentsDueAt(documentsDueAt);
        dog.setUpdatedAt(Instant.now());
        auditService.log(SecurityUtils.currentUserId(), "DOG_VALIDATE", "DOG", id, null);
        messagingService.closeDogReviewConversations(id);
        notificationService.notifyDogValidated(dog.getOwnerId(), dog.getName(), documentsDueAt);
        return toResponse(dog);
    }

    @Transactional
    public DogResponse refuse(Long id, String reason) {
        requireAdmin();
        Dog dog = dogRepository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        dog.setDossierStatus("REFUSED");
        dog.setRefusalReason(reason);
        dog.setDocumentsDueAt(null);
        dog.setUpdatedAt(Instant.now());
        auditService.log(SecurityUtils.currentUserId(), "DOG_REFUSE", "DOG", id, reason);
        return toResponse(dog);
    }

    @Transactional(readOnly = true)
    public List<PhotoResponse> listPhotos(Long dogId) {
        owned(dogId);
        return photoRepository.findByDogIdOrderBySortOrderAsc(dogId).stream().map(this::toPhoto).toList();
    }

    @Transactional
    public PhotoResponse uploadPhoto(Long dogId, MultipartFile file) {
        Dog dog = lockOwned(dogId);
        if (photoRepository.countByDogId(dog.getId()) >= MAX_PHOTOS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Maximum 3 photos par chien");
        }
        short nextOrder = nextSortOrder(dogId);
        StoredImage stored = storageService.storeImage("dogs/" + dogId + "/photos", file);
        StorageTx.deleteOnRollback(storageService, stored.storageKey());
        DogPhoto photo = new DogPhoto();
        photo.setDogId(dogId);
        photo.setStorageKey(stored.storageKey());
        photo.setContentType(stored.contentType());
        photo.setSortOrder(nextOrder);
        photo = photoRepository.save(photo);
        syncLegacyPhotoKey(dogId);
        return toPhoto(photo);
    }

    @Transactional
    public void deletePhoto(Long dogId, Long photoId) {
        lockOwned(dogId);
        DogPhoto photo = photoRepository.findByIdAndDogId(photoId, dogId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        String key = photo.getStorageKey();
        photoRepository.delete(photo);
        reindex(dogId);
        syncLegacyPhotoKey(dogId);
        StorageTx.deleteAfterCommit(storageService, key);
    }

    @Transactional
    public DocumentResponse addDocument(Long dogId, DocumentRequest request) {
        owned(dogId);
        String storageKey = storageService.createObjectKey("dogs/" + dogId, request.filename());
        DogDocument doc = new DogDocument();
        doc.setDogId(dogId);
        doc.setDocType(request.docType().name());
        doc.setStorageKey(storageKey);
        doc.setExpiresAt(request.expiresAt());
        doc.setStatus("PENDING");
        doc = documentRepository.save(doc);
        return toDocument(doc, storageService.signedPutUrl(storageKey));
    }

    /** Dépose le fichier du justificatif et remplace la pièce du même type. */
    @Transactional
    public DocumentResponse uploadDocument(
            Long dogId, com.barkwalk.dog.dto.DocType docType, java.time.LocalDate expiresAt, MultipartFile file) {
        owned(dogId);
        if (docType == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Type de document requis");
        }
        if (expiresAt == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Date d’expiration requise");
        }
        if (expiresAt.isBefore(java.time.LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le document est déjà expiré");
        }
        StoredImage stored = storageService.storeDocument("dogs/" + dogId + "/documents", file);
        StorageTx.deleteOnRollback(storageService, stored.storageKey());
        DogDocument doc = documentRepository.findByDogId(dogId).stream()
                .filter(existing -> docType.name().equals(existing.getDocType()))
                .findFirst()
                .orElseGet(DogDocument::new);
        String previousKey = doc.getStorageKey();
        doc.setDogId(dogId);
        doc.setDocType(docType.name());
        doc.setStorageKey(stored.storageKey());
        doc.setExpiresAt(expiresAt);
        doc.setStatus("PENDING");
        doc = documentRepository.save(doc);
        if (previousKey != null && !previousKey.equals(stored.storageKey())) {
            StorageTx.deleteAfterCommit(storageService, previousKey);
        }
        Dog dog = dogRepository.findById(dogId).orElse(null);
        dogDossierService.settleDocumentsAfterUpload(dog);
        return toDocument(doc, null);
    }

    @Transactional(readOnly = true)
    public List<DocumentResponse> documents(Long dogId) {
        Dog dog = dogRepository.findById(dogId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var principal = SecurityUtils.currentUser();
        if (!dog.getOwnerId().equals(principal.getId()) && !principal.getRoles().contains(Role.ADMIN)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return documentRepository.findByDogId(dogId).stream()
                .map(d -> toDocument(d, null))
                .toList();
    }

    private DocumentResponse toDocument(DogDocument doc, String uploadUrl) {
        return new DocumentResponse(
                doc.getId(),
                doc.getDocType(),
                storageService.publicMediaUrl(doc.getStorageKey()),
                uploadUrl,
                doc.getExpiresAt(),
                doc.getStatus());
    }

    private void reindex(Long dogId) {
        List<DogPhoto> remaining = photoRepository.findByDogIdOrderBySortOrderAsc(dogId);
        short order = 0;
        for (DogPhoto p : remaining) {
            p.setSortOrder(order++);
        }
        photoRepository.saveAll(remaining);
    }

    private short nextSortOrder(Long dogId) {
        List<DogPhoto> existing = photoRepository.findByDogIdOrderBySortOrderAsc(dogId);
        boolean[] used = new boolean[MAX_PHOTOS];
        for (DogPhoto p : existing) {
            if (p.getSortOrder() >= 0 && p.getSortOrder() < MAX_PHOTOS) {
                used[p.getSortOrder()] = true;
            }
        }
        for (short i = 0; i < MAX_PHOTOS; i++) {
            if (!used[i]) {
                return i;
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Maximum 3 photos par chien");
    }

    private void syncLegacyPhotoKey(Long dogId) {
        Dog dog = dogRepository.findById(dogId).orElse(null);
        if (dog == null) {
            return;
        }
        List<DogPhoto> photos = photoRepository.findByDogIdOrderBySortOrderAsc(dogId);
        dog.setPhotoKey(photos.isEmpty() ? null : photos.getFirst().getStorageKey());
        dog.setUpdatedAt(Instant.now());
    }

    private Dog owned(Long id) {
        Dog dog = dogRepository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        assertOwnerOrAdmin(dog);
        return dog;
    }

    private Dog lockOwned(Long id) {
        Dog dog = dogRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        assertOwnerOrAdmin(dog);
        return dog;
    }

    private void assertOwnerOrAdmin(Dog dog) {
        if (!dog.getOwnerId().equals(SecurityUtils.currentUserId())
                && !SecurityUtils.currentUser().getRoles().contains(Role.ADMIN)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    private void requireAdmin() {
        if (!SecurityUtils.currentUser().getRoles().contains(Role.ADMIN)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    private void apply(Dog dog, DogRequest request) {
        dog.setName(request.name());
        dog.setBreed(request.breed());
        dog.setBirthDate(request.birthDate());
        dog.setSex(request.sex());
        dog.setSterilized(request.sterilized());
        dog.setWeightKg(request.weightKg());
        dog.setSizeCategory(request.sizeCategory());
        dog.setIdentificationNumber(request.identificationNumber());
        dog.setEnergyLevel(request.energyLevel());
        dog.setSociabilityDogs(request.sociabilityDogs());
        dog.setSociabilityHumans(request.sociabilityHumans());
        dog.setRecallLevel(request.recallLevel());
        dog.setLeashPulling(request.leashPulling());
        dog.setAttentionNotes(request.attentionNotes());
        dog.setDangerCategory(request.dangerCategory());
        dog.setAvatarKey(normalizeAvatarKey(request.avatarKey()));
    }

    /** Avatar sticker 01–20 ; défaut 01. */
    static String normalizeAvatarKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return "01";
        }
        String key = raw.trim();
        if (key.matches("^(0[1-9]|1[0-9]|20)$")) {
            return key;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid avatarKey (expected 01–20)");
    }

    /**
     * Champs libres (sans revalidation) : name, weightKg, recallLevel, leashPulling, attentionNotes.
     * Le reste du profil (identité, taille, énergie, sociabilité, danger, ID…) est sensible.
     */
    static boolean sensitiveFieldsChanged(Dog dog, DogRequest request) {
        return !Objects.equals(normalize(dog.getBreed()), normalize(request.breed()))
                || !Objects.equals(dog.getBirthDate(), request.birthDate())
                || !Objects.equals(normalize(dog.getSex()), normalize(request.sex()))
                || dog.isSterilized() != request.sterilized()
                || !Objects.equals(normalize(dog.getSizeCategory()), normalize(request.sizeCategory()))
                || !Objects.equals(
                        normalize(dog.getIdentificationNumber()), normalize(request.identificationNumber()))
                || !Objects.equals(normalize(dog.getEnergyLevel()), normalize(request.energyLevel()))
                || !Objects.equals(normalize(dog.getSociabilityDogs()), normalize(request.sociabilityDogs()))
                || !Objects.equals(
                        normalize(dog.getSociabilityHumans()), normalize(request.sociabilityHumans()))
                || !Objects.equals(normalize(dog.getDangerCategory()), normalize(request.dangerCategory()));
    }

    private static String normalize(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private AdminPendingDogResponse toPendingResponse(Dog dog) {
        DogResponse base = toResponse(dog);
        Profile profile = profileRepository.findById(dog.getOwnerId()).orElse(null);
        User owner = userRepository.findById(dog.getOwnerId()).orElse(null);
        List<String> roles = owner == null
                ? List.of()
                : owner.getRoles().stream()
                        .sorted(Comparator.comparing(Enum::name))
                        .map(Enum::name)
                        .toList();
        List<DocumentResponse> documents = documentRepository.findByDogId(dog.getId()).stream()
                .map(d -> new DocumentResponse(
                        d.getId(),
                        d.getDocType(),
                        storageService.publicMediaUrl(d.getStorageKey()),
                        null,
                        d.getExpiresAt(),
                        d.getStatus()))
                .toList();
        return new AdminPendingDogResponse(
                base.id(),
                base.name(),
                base.breed(),
                base.birthDate(),
                base.sex(),
                base.sterilized(),
                base.weightKg(),
                base.sizeCategory(),
                base.identificationNumber(),
                base.energyLevel(),
                base.sociabilityDogs(),
                base.sociabilityHumans(),
                base.recallLevel(),
                base.leashPulling(),
                base.attentionNotes(),
                base.dangerCategory(),
                base.dossierStatus(),
                base.refusalReason(),
                base.createdAt(),
                base.photos(),
                base.avatarKey(),
                dog.getOwnerId(),
                profile == null ? "" : profile.getFirstName(),
                profile == null ? "" : profile.getLastName(),
                roles,
                documents);
    }

    private DogResponse toResponse(Dog dog) {
        List<PhotoResponse> photos =
                photoRepository.findByDogIdOrderBySortOrderAsc(dog.getId()).stream().map(this::toPhoto).toList();
        return new DogResponse(
                dog.getId(),
                dog.getName(),
                dog.getBreed(),
                dog.getBirthDate(),
                dog.getSex(),
                dog.isSterilized(),
                dog.getWeightKg(),
                dog.getSizeCategory(),
                dog.getIdentificationNumber(),
                dog.getEnergyLevel(),
                dog.getSociabilityDogs(),
                dog.getSociabilityHumans(),
                dog.getRecallLevel(),
                dog.getLeashPulling(),
                dog.getAttentionNotes(),
                dog.getDangerCategory(),
                dog.getDossierStatus(),
                dog.getRefusalReason(),
                dog.getCreatedAt(),
                photos,
                dog.getAvatarKey() == null || dog.getAvatarKey().isBlank() ? "01" : dog.getAvatarKey(),
                dog.getDocumentsDueAt());
    }

    private PhotoResponse toPhoto(DogPhoto photo) {
        return new PhotoResponse(photo.getId(), storageService.publicMediaUrl(photo.getStorageKey()), photo.getSortOrder());
    }
}
