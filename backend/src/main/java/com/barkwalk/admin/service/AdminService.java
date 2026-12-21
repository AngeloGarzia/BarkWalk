package com.barkwalk.admin.service;

import com.barkwalk.admin.dto.AdminDtos.DashboardResponse;
import com.barkwalk.admin.dto.AdminDtos.FinanceResponse;
import com.barkwalk.admin.dto.AdminDtos.PendingApprovalsResponse;
import com.barkwalk.admin.dto.AdminDtos.SettingResponse;
import com.barkwalk.booking.repository.BookingRepository;
import com.barkwalk.dog.repository.DogRepository;
import com.barkwalk.membership.repository.MembershipRepository;
import com.barkwalk.payment.domain.Payment;
import com.barkwalk.payment.repository.PaymentRepository;
import com.barkwalk.payment.service.PaymentService;
import com.barkwalk.user.repository.ProfileRepository;
import com.barkwalk.user.repository.UserRepository;
import com.barkwalk.walk.repository.WalkRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminService {
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;
    private final WalkRepository walkRepository;
    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final BusinessSettingsService businessSettingsService;
    private final PaymentService paymentService;
    private final DogRepository dogRepository;
    private final ProfileRepository profileRepository;

    public AdminService(
            UserRepository userRepository,
            MembershipRepository membershipRepository,
            WalkRepository walkRepository,
            BookingRepository bookingRepository,
            PaymentRepository paymentRepository,
            BusinessSettingsService businessSettingsService,
            PaymentService paymentService,
            DogRepository dogRepository,
            ProfileRepository profileRepository) {
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
        this.walkRepository = walkRepository;
        this.bookingRepository = bookingRepository;
        this.paymentRepository = paymentRepository;
        this.businessSettingsService = businessSettingsService;
        this.paymentService = paymentService;
        this.dogRepository = dogRepository;
        this.profileRepository = profileRepository;
    }

    @Transactional(readOnly = true)
    public PendingApprovalsResponse pendingApprovals() {
        long dogs = dogRepository.countByDossierStatus("PENDING");
        long profiles = profileRepository.countByReviewStatus("PENDING");
        return new PendingApprovalsResponse(dogs, profiles, dogs + profiles);
    }

    @Transactional(readOnly = true)
    public DashboardResponse dashboard() {
        int revenue = paymentRepository.findAll().stream()
                .filter(p -> "SUCCEEDED".equals(p.getStatus()))
                .mapToInt(Payment::getAmountCents)
                .sum();
        int commissions = paymentRepository.findAll().stream()
                .filter(p -> "SUCCEEDED".equals(p.getStatus()))
                .mapToInt(Payment::getCommissionCents)
                .sum();
        return new DashboardResponse(
                userRepository.count(),
                walkRepository.count(),
                bookingRepository.count(),
                membershipRepository.count(),
                revenue,
                commissions);
    }

    @Transactional(readOnly = true)
    public List<SettingResponse> settings() {
        return businessSettingsService.listBusinessSettings();
    }

    @Transactional
    public SettingResponse updateSetting(String key, String value) {
        return businessSettingsService.update(key, value);
    }

    @Transactional(readOnly = true)
    public FinanceResponse finance() {
        return new FinanceResponse(paymentService.allForAdmin());
    }
}
