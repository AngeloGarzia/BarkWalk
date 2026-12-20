package com.barkwalk.payment.service;

import com.barkwalk.auth.AppPublicUrlProperties;
import com.barkwalk.auth.EmailVerificationService;
import com.barkwalk.booking.domain.Booking;
import com.barkwalk.booking.repository.BookingRepository;
import com.barkwalk.common.SecurityUtils;
import com.barkwalk.membership.domain.Membership;
import com.barkwalk.membership.domain.MembershipPlan;
import com.barkwalk.membership.repository.MembershipPlanRepository;
import com.barkwalk.membership.repository.MembershipRepository;
import com.barkwalk.payment.domain.Payment;
import com.barkwalk.payment.domain.PaymentSession;
import com.barkwalk.payment.dto.CheckoutDtos.CheckoutUrlResponse;
import com.barkwalk.payment.repository.PaymentRepository;
import com.barkwalk.payment.repository.PaymentSessionRepository;
import com.barkwalk.payment.stripe.CheckoutSessionCreate;
import com.barkwalk.payment.stripe.CheckoutSessionCreated;
import com.barkwalk.payment.stripe.StripeGateway;
import com.barkwalk.user.repository.UserRepository;
import com.barkwalk.walk.domain.Walk;
import com.barkwalk.walk.repository.WalkRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

// Crée ou réutilise une session Stripe Checkout pour une réservation PENDING_PAYMENT.
@Service
public class CheckoutService {
    static final int MAX_ATTEMPTS = 3;
    private static final Duration STRIPE_MIN_TTL = Duration.ofMinutes(30);
    private static final DateTimeFormatter WALK_WHEN =
            DateTimeFormatter.ofPattern("d MMMM yyyy HH:mm").withZone(ZoneId.of("Europe/Paris"));

    private final BookingRepository bookingRepository;
    private final WalkRepository walkRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentSessionRepository paymentSessionRepository;
    private final StripeGateway stripeGateway;
    private final EmailVerificationService emailVerificationService;
    private final AppPublicUrlProperties publicUrlProperties;
    private final MembershipPlanRepository membershipPlanRepository;
    private final MembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final int checkoutExpiresMinutes;

    public CheckoutService(
            BookingRepository bookingRepository,
            WalkRepository walkRepository,
            PaymentRepository paymentRepository,
            PaymentSessionRepository paymentSessionRepository,
            StripeGateway stripeGateway,
            EmailVerificationService emailVerificationService,
            AppPublicUrlProperties publicUrlProperties,
            MembershipPlanRepository membershipPlanRepository,
            MembershipRepository membershipRepository,
            UserRepository userRepository,
            @Value("${stripe.checkout.expires-minutes:30}") int checkoutExpiresMinutes) {
        this.bookingRepository = bookingRepository;
        this.walkRepository = walkRepository;
        this.paymentRepository = paymentRepository;
        this.paymentSessionRepository = paymentSessionRepository;
        this.stripeGateway = stripeGateway;
        this.emailVerificationService = emailVerificationService;
        this.publicUrlProperties = publicUrlProperties;
        this.membershipPlanRepository = membershipPlanRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.checkoutExpiresMinutes = checkoutExpiresMinutes;
    }

    @Transactional
    public CheckoutUrlResponse startBookingCheckout(Long bookingId) {
        Long userId = SecurityUtils.currentUserId();
        emailVerificationService.requireVerified(userId);
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!booking.getUserId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (!"PENDING_PAYMENT".equals(booking.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Booking not awaiting payment");
        }
        Instant now = Instant.now();
        if (booking.getPaymentExpiresAt() != null && !booking.getPaymentExpiresAt().isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Payment window expired");
        }
        Payment existing = paymentRepository.findByBookingId(bookingId).orElse(null);
        if (existing != null && "SUCCEEDED".equals(existing.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Booking already paid");
        }
        if (booking.getPriceCents() <= 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Booking not awaiting payment");
        }

        List<PaymentSession> sessions = paymentSessionRepository.findByBookingIdOrderByAttemptDesc(bookingId);
        PaymentSession open = sessions.stream()
                .filter(session -> "OPEN".equals(session.getStatus()) && session.getExpiresAt().isAfter(now))
                .findFirst()
                .orElse(null);
        if (open != null) {
            return new CheckoutUrlResponse(open.getCheckoutUrl());
        }

        int nextAttempt = sessions.isEmpty() ? 1 : sessions.getFirst().getAttempt() + 1;
        if (nextAttempt > MAX_ATTEMPTS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Too many checkout attempts");
        }

        Walk walk = walkRepository.findById(booking.getWalkId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Walk not found"));
        Instant expiresAt = sessionExpiry(now, booking.getPaymentExpiresAt());
        String base = trimSlash(publicUrlProperties.getPublicUrl());
        Map<String, String> metadata = new LinkedHashMap<>();
        metadata.put("booking_id", String.valueOf(booking.getId()));
        CheckoutSessionCreated created = stripeGateway.createCheckoutSession(new CheckoutSessionCreate(
                "booking-" + booking.getId() + "-" + nextAttempt,
                "payment",
                "eur",
                booking.getPriceCents(),
                productName(walk),
                base + "/paiement/succes?booking=" + booking.getId(),
                base + "/paiement/annule?booking=" + booking.getId(),
                "booking-" + booking.getId(),
                metadata,
                expiresAt,
                "fr"));

        PaymentSession session = new PaymentSession();
        session.setBookingId(booking.getId());
        session.setStripeSessionId(created.sessionId());
        session.setCheckoutUrl(created.url());
        session.setAttempt(nextAttempt);
        session.setStatus("OPEN");
        session.setAmountCents(booking.getPriceCents());
        session.setCurrency("EUR");
        session.setExpiresAt(created.expiresAt() == null ? expiresAt : created.expiresAt());
        paymentSessionRepository.save(session);
        booking.setStripeSessionId(created.sessionId());
        bookingRepository.save(booking);
        return new CheckoutUrlResponse(created.url());
    }

    /**
     * Adhésion : paiement unique {@code mode=payment}. Le plan a un {@code intervalUnit}
     * pour la période locale, pas un abonnement Stripe récurrent.
     */
    @Transactional
    public CheckoutUrlResponse startMembershipCheckout(Long planId) {
        Long userId = SecurityUtils.currentUserId();
        emailVerificationService.requireVerified(userId);
        userRepository
                .findByIdForUpdate(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        MembershipPlan plan = membershipPlanRepository.findById(planId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Plan not found"));
        if (!plan.isActive()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Plan inactive");
        }
        if (membershipRepository.findFirstByUserIdAndStatusOrderByCreatedAtDesc(userId, "ACTIVE").isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Already active member");
        }
        Membership membership = membershipRepository
                .findFirstByUserIdAndPlanIdAndStatusOrderByCreatedAtDesc(userId, plan.getId(), "INCOMPLETE")
                .orElseGet(() -> {
                    Membership created = new Membership();
                    created.setUserId(userId);
                    created.setPlanId(plan.getId());
                    created.setStatus("INCOMPLETE");
                    return membershipRepository.save(created);
                });
        Payment existing = paymentRepository.findByMembershipId(membership.getId()).orElse(null);
        if (existing != null && "SUCCEEDED".equals(existing.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Membership already paid");
        }
        Instant now = Instant.now();
        List<PaymentSession> sessions =
                paymentSessionRepository.findByMembershipIdOrderByAttemptDesc(membership.getId());
        PaymentSession open = sessions.stream()
                .filter(session -> "OPEN".equals(session.getStatus()) && session.getExpiresAt().isAfter(now))
                .findFirst()
                .orElse(null);
        if (open != null) {
            return new CheckoutUrlResponse(open.getCheckoutUrl());
        }
        int nextAttempt = sessions.isEmpty() ? 1 : sessions.getFirst().getAttempt() + 1;
        if (nextAttempt > MAX_ATTEMPTS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Too many checkout attempts");
        }
        Instant expiresAt = sessionExpiry(now, now.plus(Duration.ofMinutes(Math.max(checkoutExpiresMinutes, 30))));
        String base = trimSlash(publicUrlProperties.getPublicUrl());
        Map<String, String> metadata = new LinkedHashMap<>();
        metadata.put("membership_id", String.valueOf(membership.getId()));
        CheckoutSessionCreated created = stripeGateway.createCheckoutSession(new CheckoutSessionCreate(
                "membership-" + membership.getId() + "-" + nextAttempt,
                "payment",
                "eur",
                plan.getPriceCents(),
                plan.getName() == null ? "Adhésion" : plan.getName(),
                base + "/paiement/succes?membership=" + membership.getId(),
                base + "/paiement/annule?membership=" + membership.getId(),
                "membership-" + membership.getId(),
                metadata,
                expiresAt,
                "fr"));
        PaymentSession session = new PaymentSession();
        session.setMembershipId(membership.getId());
        session.setStripeSessionId(created.sessionId());
        session.setCheckoutUrl(created.url());
        session.setAttempt(nextAttempt);
        session.setStatus("OPEN");
        session.setAmountCents(plan.getPriceCents());
        session.setCurrency("EUR");
        session.setExpiresAt(created.expiresAt() == null ? expiresAt : created.expiresAt());
        paymentSessionRepository.save(session);
        return new CheckoutUrlResponse(created.url());
    }

    Instant sessionExpiry(Instant now, Instant paymentExpiresAt) {
        Instant configured = now.plus(Duration.ofMinutes(Math.max(checkoutExpiresMinutes, 30)));
        Instant window = paymentExpiresAt == null ? configured : paymentExpiresAt;
        Instant chosen = window.isAfter(configured) ? window : configured;
        Instant minimum = now.plus(STRIPE_MIN_TTL);
        return chosen.isBefore(minimum) ? minimum : chosen;
    }

    private static String productName(Walk walk) {
        String title = walk.getTitle() == null ? "Balade" : walk.getTitle();
        if (walk.getStartsAt() == null) {
            return title;
        }
        return title + " — " + WALK_WHEN.format(walk.getStartsAt());
    }

    private static String trimSlash(String url) {
        if (url == null || url.isBlank()) {
            return "http://localhost:4200";
        }
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
