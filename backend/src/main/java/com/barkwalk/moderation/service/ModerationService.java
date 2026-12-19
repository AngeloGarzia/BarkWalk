package com.barkwalk.moderation.service;

import com.barkwalk.common.AuditService;
import com.barkwalk.common.SecurityUtils;
import com.barkwalk.dog.repository.DogRepository;
import com.barkwalk.messaging.repository.ConversationRepository;
import com.barkwalk.messaging.repository.MessageRepository;
import com.barkwalk.moderation.domain.Report;
import com.barkwalk.moderation.domain.ReportTargetType;
import com.barkwalk.moderation.dto.ModerationDtos.CreateReportRequest;
import com.barkwalk.moderation.dto.ModerationDtos.DecideRequest;
import com.barkwalk.moderation.dto.ModerationDtos.ReportResponse;
import com.barkwalk.moderation.repository.ReportRepository;
import com.barkwalk.review.repository.ReviewRepository;
import com.barkwalk.user.repository.ProfileRepository;
import com.barkwalk.user.repository.UserRepository;
import com.barkwalk.user.service.CommunityOrgService;
import com.barkwalk.walk.repository.WalkPhotoRepository;
import com.barkwalk.walk.repository.WalkRepository;
import com.barkwalk.walk.service.WalkPhotoService;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ModerationService {
    private final ReportRepository reportRepository;
    private final AuditService auditService;
    private final CommunityOrgService communityOrgService;
    private final WalkPhotoService walkPhotoService;
    private final UserRepository userRepository;
    private final WalkRepository walkRepository;
    private final WalkPhotoRepository walkPhotoRepository;
    private final ReviewRepository reviewRepository;
    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final DogRepository dogRepository;
    private final ProfileRepository profileRepository;

    public ModerationService(
            ReportRepository reportRepository,
            AuditService auditService,
            CommunityOrgService communityOrgService,
            WalkPhotoService walkPhotoService,
            UserRepository userRepository,
            WalkRepository walkRepository,
            WalkPhotoRepository walkPhotoRepository,
            ReviewRepository reviewRepository,
            ConversationRepository conversationRepository,
            MessageRepository messageRepository,
            DogRepository dogRepository,
            ProfileRepository profileRepository) {
        this.reportRepository = reportRepository;
        this.auditService = auditService;
        this.communityOrgService = communityOrgService;
        this.walkPhotoService = walkPhotoService;
        this.userRepository = userRepository;
        this.walkRepository = walkRepository;
        this.walkPhotoRepository = walkPhotoRepository;
        this.reviewRepository = reviewRepository;
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.dogRepository = dogRepository;
        this.profileRepository = profileRepository;
    }

    @Transactional
    public ReportResponse create(CreateReportRequest body) {
        ReportTargetType targetType = ReportTargetType.parse(body.targetType());
        requireTargetExists(targetType, body.targetId());
        Long reporterId = SecurityUtils.currentUserId();
        if (reportRepository.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(
                reporterId, targetType.name(), body.targetId(), "OPEN")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Report already open for this target");
        }
        Report report = new Report();
        report.setReporterId(reporterId);
        report.setTargetType(targetType.name());
        report.setTargetId(body.targetId());
        report.setReason(body.reason());
        report.setStatus("OPEN");
        return toResponse(reportRepository.save(report));
    }

    @Transactional(readOnly = true)
    public List<ReportResponse> openReports() {
        return reportRepository.findByStatusOrderByCreatedAtDesc("OPEN").stream().map(this::toResponse).toList();
    }

    @Transactional
    public ReportResponse decide(Long id, DecideRequest body) {
        Report report = reportRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if ("CLOSED".equals(report.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Report already closed");
        }
        report.setStatus("CLOSED");
        report.setDecision(body.decision());
        report.setDecidedBy(SecurityUtils.currentUserId());
        report.setDecidedAt(Instant.now());
        auditService.log(SecurityUtils.currentUserId(), "REPORT_DECIDE", "REPORT", id, body.decision());
        if ("USER".equals(report.getTargetType()) && "VALIDATED".equalsIgnoreCase(body.decision())) {
            communityOrgService.evaluateRevocation(report.getTargetId());
        }
        if ("WALK_PHOTO".equals(report.getTargetType())) {
            if ("HIDE".equalsIgnoreCase(body.decision()) || "HIDDEN".equalsIgnoreCase(body.decision())) {
                walkPhotoService.hide(report.getTargetId());
            } else if ("DELETE".equalsIgnoreCase(body.decision()) || "DELETED".equalsIgnoreCase(body.decision())) {
                walkPhotoService.deleteById(report.getTargetId());
            }
        }
        return toResponse(report);
    }

    private void requireTargetExists(ReportTargetType targetType, Long targetId) {
        boolean exists = switch (targetType) {
            case USER -> userRepository.existsById(targetId);
            case CONVERSATION -> conversationRepository.existsById(targetId);
            case WALK -> walkRepository.existsById(targetId);
            case WALK_PHOTO -> walkPhotoRepository.existsById(targetId);
            case REVIEW -> reviewRepository.existsById(targetId);
            case MESSAGE -> messageRepository.existsById(targetId);
            case DOG -> dogRepository.existsById(targetId);
            case PROFILE -> profileRepository.existsById(targetId);
        };
        if (!exists) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Report target not found");
        }
    }

    private ReportResponse toResponse(Report r) {
        return new ReportResponse(
                r.getId(),
                r.getReporterId(),
                r.getTargetType(),
                r.getTargetId(),
                r.getReason(),
                r.getStatus(),
                r.getDecision(),
                r.getDecidedBy(),
                r.getDecidedAt());
    }
}
