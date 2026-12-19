package com.barkwalk.user.service;

import com.barkwalk.attendance.domain.Attendance;
import com.barkwalk.attendance.repository.AttendanceRepository;
import com.barkwalk.booking.domain.Booking;
import com.barkwalk.booking.repository.BookingRepository;
import com.barkwalk.booking.repository.WaitlistEntryRepository;
import com.barkwalk.common.PrivacyService;
import com.barkwalk.common.SecurityUtils;
import com.barkwalk.dog.domain.Dog;
import com.barkwalk.dog.repository.DogDocumentRepository;
import com.barkwalk.dog.repository.DogPhotoRepository;
import com.barkwalk.dog.repository.DogRepository;
import com.barkwalk.messaging.domain.ConversationMember;
import com.barkwalk.messaging.domain.Message;
import com.barkwalk.messaging.repository.ConversationMemberRepository;
import com.barkwalk.messaging.repository.MessageRepository;
import com.barkwalk.moderation.repository.ReportRepository;
import com.barkwalk.review.repository.ReviewRepository;
import com.barkwalk.review.repository.WalkRatingRepository;
import com.barkwalk.user.domain.Profile;
import com.barkwalk.user.domain.User;
import com.barkwalk.user.dto.PersonalDataExportDtos.AccountExport;
import com.barkwalk.user.dto.PersonalDataExportDtos.AttendanceExport;
import com.barkwalk.user.dto.PersonalDataExportDtos.BookingExport;
import com.barkwalk.user.dto.PersonalDataExportDtos.DogDocumentExport;
import com.barkwalk.user.dto.PersonalDataExportDtos.DogExport;
import com.barkwalk.user.dto.PersonalDataExportDtos.MessageExport;
import com.barkwalk.user.dto.PersonalDataExportDtos.PersonalDataExport;
import com.barkwalk.user.dto.PersonalDataExportDtos.ProfileExport;
import com.barkwalk.user.dto.PersonalDataExportDtos.RatingExport;
import com.barkwalk.user.dto.PersonalDataExportDtos.ReportExport;
import com.barkwalk.user.dto.PersonalDataExportDtos.ReviewExport;
import com.barkwalk.user.dto.PersonalDataExportDtos.WaitlistExport;
import com.barkwalk.user.dto.PersonalDataExportDtos.WalkPhotoExport;
import com.barkwalk.user.dto.PersonalDataExportDtos.WalkerExport;
import com.barkwalk.user.repository.ProfilePhotoRepository;
import com.barkwalk.user.repository.ProfileRepository;
import com.barkwalk.user.repository.UserRepository;
import com.barkwalk.walk.repository.WalkPhotoRepository;
import com.barkwalk.walker.domain.WalkerProfile;
import com.barkwalk.walker.repository.WalkerProfileRepository;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PersonalDataExportService {

    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final ProfilePhotoRepository profilePhotoRepository;
    private final DogRepository dogRepository;
    private final DogPhotoRepository dogPhotoRepository;
    private final DogDocumentRepository dogDocumentRepository;
    private final WalkerProfileRepository walkerProfileRepository;
    private final BookingRepository bookingRepository;
    private final WaitlistEntryRepository waitlistEntryRepository;
    private final AttendanceRepository attendanceRepository;
    private final MessageRepository messageRepository;
    private final ConversationMemberRepository conversationMemberRepository;
    private final ReviewRepository reviewRepository;
    private final WalkRatingRepository walkRatingRepository;
    private final ReportRepository reportRepository;
    private final WalkPhotoRepository walkPhotoRepository;
    private final PrivacyService privacyService;
    private final ExportRateLimiter exportRateLimiter;

    public PersonalDataExportService(
            UserRepository userRepository,
            ProfileRepository profileRepository,
            ProfilePhotoRepository profilePhotoRepository,
            DogRepository dogRepository,
            DogPhotoRepository dogPhotoRepository,
            DogDocumentRepository dogDocumentRepository,
            WalkerProfileRepository walkerProfileRepository,
            BookingRepository bookingRepository,
            WaitlistEntryRepository waitlistEntryRepository,
            AttendanceRepository attendanceRepository,
            MessageRepository messageRepository,
            ConversationMemberRepository conversationMemberRepository,
            ReviewRepository reviewRepository,
            WalkRatingRepository walkRatingRepository,
            ReportRepository reportRepository,
            WalkPhotoRepository walkPhotoRepository,
            PrivacyService privacyService,
            ExportRateLimiter exportRateLimiter) {
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.profilePhotoRepository = profilePhotoRepository;
        this.dogRepository = dogRepository;
        this.dogPhotoRepository = dogPhotoRepository;
        this.dogDocumentRepository = dogDocumentRepository;
        this.walkerProfileRepository = walkerProfileRepository;
        this.bookingRepository = bookingRepository;
        this.waitlistEntryRepository = waitlistEntryRepository;
        this.attendanceRepository = attendanceRepository;
        this.messageRepository = messageRepository;
        this.conversationMemberRepository = conversationMemberRepository;
        this.reviewRepository = reviewRepository;
        this.walkRatingRepository = walkRatingRepository;
        this.reportRepository = reportRepository;
        this.walkPhotoRepository = walkPhotoRepository;
        this.privacyService = privacyService;
        this.exportRateLimiter = exportRateLimiter;
    }

    @Transactional(readOnly = true)
    public PersonalDataExport exportMine() {
        Long userId = SecurityUtils.currentUserId();
        exportRateLimiter.check(userId);
        User user = userRepository
                .findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Profile profile = profileRepository.findById(userId).orElse(null);

        List<DogExport> dogs = dogRepository.findByOwnerIdOrderByNameAsc(userId).stream()
                .map(this::toDog)
                .toList();
        WalkerExport walker = walkerProfileRepository.findByUserId(userId).map(this::toWalker).orElse(null);

        List<Booking> bookings = bookingRepository.findByUserIdOrderByCreatedAtDesc(userId);
        List<AttendanceExport> attendances = new ArrayList<>();
        for (Booking booking : bookings) {
            attendanceRepository.findByBookingId(booking.getId()).ifPresent(a -> attendances.add(toAttendance(a)));
        }

        List<MessageExport> messages = messageRepository.findBySenderIdOrderByCreatedAtAsc(userId).stream()
                .map(m -> toMessage(m, userId))
                .toList();

        return new PersonalDataExport(
                new AccountExport(
                        user.getEmail(),
                        user.getCreatedAt(),
                        user.getUpdatedAt(),
                        user.getTermsAcceptedAt(),
                        user.getTermsVersion()),
                toProfile(profile),
                dogs,
                walker,
                bookings.stream().map(this::toBooking).toList(),
                waitlistEntryRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                        .map(w -> new WaitlistExport(
                                w.getId(), w.getWalkId(), w.getDogId(), w.getStatus(), w.getPosition(), w.getCreatedAt()))
                        .toList(),
                attendances,
                messages,
                reviewRepository.findByAuthorIdOrderByCreatedAtDesc(userId).stream()
                        .map(r -> new ReviewExport(r.getWalkId(), r.getRating(), r.getComment(), r.getCreatedAt()))
                        .toList(),
                walkRatingRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                        .map(r -> new RatingExport(r.getWalkId(), r.getRating(), r.getComment(), r.getCreatedAt()))
                        .toList(),
                reportRepository.findByReporterIdOrderByCreatedAtDesc(userId).stream()
                        .map(r -> new ReportExport(
                                r.getTargetType(), r.getTargetId(), r.getReason(), r.getStatus(), r.getCreatedAt()))
                        .toList(),
                walkPhotoRepository.findByUploadedByOrderByCreatedAtDesc(userId).stream()
                        .map(p -> new WalkPhotoExport(
                                p.getWalkId(), p.getKind(), p.getCaption(), p.getStorageKey(), p.getCreatedAt()))
                        .toList());
    }

    private ProfileExport toProfile(Profile profile) {
        if (profile == null) {
            return null;
        }
        List<String> photos = profilePhotoRepository.findByUserIdOrderBySortOrderAsc(profile.getUserId()).stream()
                .map(p -> p.getStorageKey())
                .toList();
        return new ProfileExport(
                profile.getFirstName(),
                profile.getLastName(),
                profile.getPseudo(),
                profile.getPhone(),
                profile.getBio(),
                profile.getCityId(),
                profile.getPhotoKey(),
                photos);
    }

    private DogExport toDog(Dog dog) {
        List<String> photos = dogPhotoRepository.findByDogIdOrderBySortOrderAsc(dog.getId()).stream()
                .map(p -> p.getStorageKey())
                .toList();
        List<DogDocumentExport> documents = dogDocumentRepository.findByDogId(dog.getId()).stream()
                .map(d -> new DogDocumentExport(d.getDocType(), d.getExpiresAt(), d.getStatus()))
                .toList();
        return new DogExport(
                dog.getId(),
                dog.getName(),
                dog.getBreed(),
                dog.getBirthDate(),
                dog.getSex(),
                dog.isSterilized(),
                dog.getSizeCategory(),
                dog.getIdentificationNumber(),
                dog.getPhotoKey(),
                photos,
                dog.getDossierStatus(),
                documents);
    }

    private WalkerExport toWalker(WalkerProfile walker) {
        String siret = walker.getSiret();
        if (siret != null && siret.isBlank()) {
            siret = null;
        }
        return new WalkerExport(
                walker.getWalkerType(), walker.getStatus(), walker.getBio(), siret, walker.getRcProExpiresAt());
    }

    private BookingExport toBooking(Booking booking) {
        return new BookingExport(
                booking.getId(),
                booking.getWalkId(),
                booking.getDogId(),
                booking.getStatus(),
                booking.isTrial(),
                booking.getCreatedAt(),
                booking.getConfirmedAt());
    }

    private AttendanceExport toAttendance(Attendance attendance) {
        return new AttendanceExport(
                attendance.getBookingId(),
                attendance.getDepartureStatus(),
                attendance.getDepartureAt(),
                attendance.getReturnStatus(),
                attendance.getReturnAt());
    }

    private MessageExport toMessage(Message message, Long userId) {
        String counterpart = conversationMemberRepository.findByConversationId(message.getConversationId()).stream()
                .map(ConversationMember::getUserId)
                .filter(id -> !id.equals(userId))
                .findFirst()
                .map(this::counterpartPseudo)
                .orElse(null);
        return new MessageExport(message.getConversationId(), counterpart, message.getBody(), message.getCreatedAt());
    }

    // Uniquement le pseudo public (ou le libellé anonymisé), jamais l'e-mail ni le téléphone.
    private String counterpartPseudo(Long otherUserId) {
        User other = userRepository.findById(otherUserId).orElse(null);
        if (other == null || other.isDeleted()) {
            return PrivacyService.ANONYMIZED_DISPLAY_NAME;
        }
        return profileRepository
                .findById(otherUserId)
                .map(Profile::getPseudo)
                .filter(pseudo -> pseudo != null && !pseudo.isBlank())
                .map(String::trim)
                .orElseGet(() -> privacyService.displayName(otherUserId));
    }
}
