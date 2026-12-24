package com.barkwalk.payment.service;

import com.barkwalk.booking.domain.Booking;
import com.barkwalk.booking.repository.BookingRepository;
import com.barkwalk.booking.service.BookingService;
import com.barkwalk.common.AuditService;
import com.barkwalk.common.SecurityUtils;
import com.barkwalk.membership.domain.Membership;
import com.barkwalk.membership.domain.MembershipPlan;
import com.barkwalk.membership.repository.MembershipPlanRepository;
import com.barkwalk.membership.repository.MembershipRepository;
import com.barkwalk.membership.service.MembershipService;
import com.barkwalk.payment.domain.Payment;
import com.barkwalk.payment.domain.WebhookEvent;
import com.barkwalk.payment.dto.PaymentDtos.PaymentResponse;
import com.barkwalk.payment.dto.PaymentDtos.WebhookAck;
import com.barkwalk.payment.repository.PaymentRepository;
import com.barkwalk.payment.repository.PaymentSessionRepository;
import com.barkwalk.payment.repository.WebhookEventRepository;
import com.barkwalk.payment.stripe.StripeGateway;
import com.barkwalk.walk.domain.Walk;
import com.barkwalk.walk.repository.WalkRepository;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Event;
import com.stripe.net.Webhook;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class PaymentService {
    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final String PROVIDER = "stripe";
    private static final String EXPECTED_CURRENCY = "eur";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final WebhookEventRepository webhookEventRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentSessionRepository paymentSessionRepository;
    private final BookingRepository bookingRepository;
    private final WalkRepository walkRepository;
    private final BookingService bookingService;
    private final MembershipService membershipService;
    private final MembershipRepository membershipRepository;
    private final MembershipPlanRepository membershipPlanRepository;
    private final CommissionCalculator commissionCalculator;
    private final StripeGateway stripeGateway;
    private final AuditService auditService;
    private final String webhookSecret;

    public PaymentService(
            WebhookEventRepository webhookEventRepository,
            PaymentRepository paymentRepository,
            PaymentSessionRepository paymentSessionRepository,
            BookingRepository bookingRepository,
            WalkRepository walkRepository,
            BookingService bookingService,
            MembershipService membershipService,
            MembershipRepository membershipRepository,
            MembershipPlanRepository membershipPlanRepository,
            CommissionCalculator commissionCalculator,
            StripeGateway stripeGateway,
            AuditService auditService,
            @Value("${stripe.webhook-secret:${barkwalk.stripe.webhook-secret:}}") String webhookSecret) {
        this.webhookEventRepository = webhookEventRepository;
        this.paymentRepository = paymentRepository;
        this.paymentSessionRepository = paymentSessionRepository;
        this.bookingRepository = bookingRepository;
        this.walkRepository = walkRepository;
        this.bookingService = bookingService;
        this.membershipService = membershipService;
        this.membershipRepository = membershipRepository;
        this.membershipPlanRepository = membershipPlanRepository;
        this.commissionCalculator = commissionCalculator;
        this.stripeGateway = stripeGateway;
        this.auditService = auditService;
        this.webhookSecret = webhookSecret;
    }

    @Transactional
    public WebhookAck handleWebhook(String signature, String rawPayload) {
        // Fail closed : sans secret, impossible de distinguer Stripe d'un appel forgé.
        if (webhookSecret == null || webhookSecret.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Stripe webhook not configured");
        }
        if (signature == null || signature.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing Stripe signature");
        }
        Event event;
        try {
            event = Webhook.constructEvent(rawPayload, signature, webhookSecret);
        } catch (SignatureVerificationException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Stripe signature");
        }

        if (webhookEventRepository.existsByProviderAndEventId(PROVIDER, event.getId())) {
            return new WebhookAck("duplicate");
        }
        WebhookEvent webhookEvent = new WebhookEvent();
        webhookEvent.setProvider(PROVIDER);
        webhookEvent.setEventId(event.getId());
        webhookEventRepository.save(webhookEvent);

        JsonNode root = JSON.readTree(rawPayload);
        JsonNode object = root.path("data").path("object");
        if ("checkout.session.completed".equals(event.getType())) {
            if ("paid".equals(textOrNull(object.path("payment_status")))) {
                confirmPaidObject(object, event.getType());
            } else {
                log.warn("Stripe checkout completed without paid status, ignored");
            }
        } else if ("payment_intent.succeeded".equals(event.getType())) {
            confirmPaidObject(object, event.getType());
        } else if ("checkout.session.expired".equals(event.getType())) {
            expireCheckout(object);
        }
        return new WebhookAck("ok");
    }

    private void confirmPaidObject(JsonNode object, String eventType) {
        Integer stripeAmountCents = stripeAmountCents(object);
        String currency = stripeCurrency(object);
        String paymentRef = stripePaymentRef(object);
        metadataLong(object, "booking_id").ifPresent(bookingId ->
                confirmBooking(bookingId, paymentRef, stripeAmountCents, currency, eventType));
        metadataLong(object, "membership_id").ifPresent(membershipId ->
                confirmMembership(membershipId, paymentRef, stripeAmountCents, currency, eventType));
        markSession(textOrNull(object.path("id")), "COMPLETE");
    }

    private void confirmBooking(
            Long bookingId, String paymentRef, Integer stripeAmountCents, String currency, String eventType) {
        Booking booking = bookingRepository.findById(bookingId).orElse(null);
        if (booking == null) {
            log.warn("Stripe {} ignored: booking missing", eventType);
            autoRefund(paymentRef, "refund-booking-" + bookingId, "booking", bookingId, "booking_missing");
            return;
        }
        if ("CONFIRMED".equals(booking.getStatus())) {
            // Doublon normal : checkout.session.completed puis payment_intent.succeeded.
            refundDuplicatePayment(
                    paymentRepository.findByBookingId(bookingId),
                    paymentRef,
                    "refund-booking-" + bookingId + "-" + paymentRef,
                    "booking",
                    bookingId);
            return;
        }
        if (isTerminalBooking(booking.getStatus())) {
            log.warn("Stripe {} ignored: booking already closed id={}", eventType, bookingId);
            autoRefund(paymentRef, "refund-booking-" + bookingId, "booking", bookingId, "booking_closed");
            recordClosedBookingRefund(booking, paymentRef);
            return;
        }
        if (!amountMatches(stripeAmountCents, currency, booking.getPriceCents())) {
            log.warn("Stripe {} amount or currency mismatch for booking id={}", eventType, bookingId);
            autoRefund(paymentRef, "refund-booking-" + bookingId, "booking", bookingId, "amount_mismatch");
            recordClosedBookingRefund(booking, paymentRef);
            return;
        }
        // Confirmation uniquement côté serveur ; jamais via retour navigateur.
        bookingService.confirmPayment(bookingId);
        recordBookingPayment(bookingId, booking, paymentRef, booking.getPriceCents());
    }

    private void confirmMembership(
            Long membershipId, String paymentRef, Integer stripeAmountCents, String currency, String eventType) {
        Membership membership = membershipRepository.findById(membershipId).orElse(null);
        if (membership == null) {
            log.warn("Stripe {} ignored: membership missing", eventType);
            autoRefund(
                    paymentRef, "refund-membership-" + membershipId, "membership", membershipId, "membership_missing");
            return;
        }
        if ("ACTIVE".equals(membership.getStatus())) {
            refundDuplicatePayment(
                    paymentRepository.findByMembershipId(membershipId),
                    paymentRef,
                    "refund-membership-" + membershipId + "-" + paymentRef,
                    "membership",
                    membershipId);
            return;
        }
        if ("CANCELLED".equals(membership.getStatus()) || "EXPIRED".equals(membership.getStatus())) {
            log.warn("Stripe {} ignored: membership already closed id={}", eventType, membershipId);
            autoRefund(
                    paymentRef, "refund-membership-" + membershipId, "membership", membershipId, "membership_closed");
            return;
        }
        MembershipPlan plan = membershipPlanRepository.findById(membership.getPlanId()).orElse(null);
        int expected = plan == null ? -1 : plan.getPriceCents();
        if (!amountMatches(stripeAmountCents, currency, expected)) {
            log.warn("Stripe {} amount or currency mismatch for membership id={}", eventType, membershipId);
            autoRefund(
                    paymentRef, "refund-membership-" + membershipId, "membership", membershipId, "amount_mismatch");
            return;
        }
        Membership activated = membershipService.activateOnPayment(membershipId);
        recordMembershipPayment(activated, paymentRef, expected);
    }

    // Un second PaymentIntent sur une réservation déjà confirmée doit être remboursé.
    private void refundDuplicatePayment(
            Optional<Payment> recorded,
            String paymentRef,
            String idempotencyKey,
            String entityType,
            Long entityId) {
        if (recorded.isEmpty()) {
            return;
        }
        String recordedIntent = recorded.get().getStripePaymentIntent();
        if (recordedIntent == null || recordedIntent.isBlank()) {
            return;
        }
        if (recordedIntent.equals(paymentRef)) {
            return;
        }
        autoRefund(paymentRef, idempotencyKey, entityType, entityId, "duplicate_payment");
    }

    private void autoRefund(
            String paymentIntentId, String idempotencyKey, String entityType, Long entityId, String reason) {
        if (paymentIntentId == null || paymentIntentId.isBlank() || !paymentIntentId.startsWith("pi_")) {
            log.warn("Stripe auto-refund skipped: payment intent missing");
            return;
        }
        Optional<Payment> existing = paymentRepository.findByStripePaymentIntent(paymentIntentId);
        if (existing.isPresent() && existing.get().getRefundedAt() != null) {
            return;
        }
        stripeGateway.refundPaymentIntent(paymentIntentId, idempotencyKey);
        auditService.log(null, "PAYMENT_AUTO_REFUND", entityType, entityId, reason);
        existing.ifPresent(payment -> {
            payment.setStatus("REFUNDED");
            payment.setRefundAmountCents(payment.getAmountCents());
            payment.setRefundedAt(java.time.Instant.now());
            payment.setRefundReason(reason);
            paymentRepository.save(payment);
        });
    }

    private void recordClosedBookingRefund(Booking booking, String paymentIntentId) {
        if (booking.getId() == null || paymentRepository.findByBookingId(booking.getId()).isPresent()) {
            return;
        }
        Payment payment = new Payment();
        payment.setUserId(booking.getUserId());
        payment.setBookingId(booking.getId());
        payment.setAmountCents(Math.max(booking.getPriceCents(), 0));
        payment.setPaymentType("BOOKING");
        payment.setStatus("REFUNDED");
        payment.setStripePaymentIntent(paymentIntentId);
        payment.setRefundAmountCents(payment.getAmountCents());
        payment.setRefundedAt(java.time.Instant.now());
        payment.setRefundReason("auto_refund");
        payment.setCommissionCents(0);
        paymentRepository.save(payment);
    }

    private void expireCheckout(JsonNode object) {
        markSession(textOrNull(object.path("id")), "EXPIRED");
        metadataLong(object, "booking_id").ifPresent(bookingService::expirePendingPayment);
    }

    private void markSession(String stripeSessionId, String status) {
        if (stripeSessionId == null || !stripeSessionId.startsWith("cs_")) {
            return;
        }
        paymentSessionRepository.findByStripeSessionId(stripeSessionId).ifPresent(session -> {
            if ("OPEN".equals(session.getStatus())) {
                session.setStatus(status);
                paymentSessionRepository.save(session);
            }
        });
    }

    private static boolean amountMatches(Integer stripeAmountCents, String currency, int expectedCents) {
        if (stripeAmountCents == null || currency == null || expectedCents < 0) {
            return false;
        }
        return stripeAmountCents == expectedCents && EXPECTED_CURRENCY.equalsIgnoreCase(currency);
    }

    private static boolean isTerminalBooking(String status) {
        return "CONFIRMED".equals(status)
                || "COMPLETED".equals(status)
                || "CANCELLED_FREE".equals(status)
                || "CANCELLED_LATE".equals(status);
    }

    // Checkout / PaymentIntent : metadata.booking_id et metadata.membership_id posés à la création.
    private static Optional<Long> metadataLong(JsonNode object, String key) {
        JsonNode node = object.path("metadata").path(key);
        if (node.isMissingNode() || node.isNull()) {
            return Optional.empty();
        }
        String raw = node.asString();
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(Long.valueOf(raw));
    }

    private static String stripePaymentRef(JsonNode object) {
        String paymentIntent = textOrNull(object.path("payment_intent"));
        if (paymentIntent != null) {
            return paymentIntent;
        }
        return textOrNull(object.path("id"));
    }

    private static Integer stripeAmountCents(JsonNode object) {
        JsonNode amountTotal = object.path("amount_total");
        if (!amountTotal.isMissingNode() && !amountTotal.isNull()) {
            return amountTotal.asInt();
        }
        JsonNode amount = object.path("amount");
        if (!amount.isMissingNode() && !amount.isNull()) {
            return amount.asInt();
        }
        return null;
    }

    private static String stripeCurrency(JsonNode object) {
        return textOrNull(object.path("currency"));
    }

    private static String textOrNull(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String raw = node.asString();
        return raw == null || raw.isBlank() ? null : raw;
    }

    private void recordMembershipPayment(Membership membership, String paymentIntentId, Integer amountCents) {
        if (paymentRepository.findByMembershipId(membership.getId()).isPresent()) {
            return;
        }
        Payment payment = new Payment();
        payment.setUserId(membership.getUserId());
        payment.setMembershipId(membership.getId());
        payment.setAmountCents(amountCents == null ? 0 : amountCents);
        payment.setPaymentType("MEMBERSHIP");
        payment.setStatus("SUCCEEDED");
        if (paymentIntentId != null) {
            payment.setStripePaymentIntent(paymentIntentId);
        }
        payment.setCommissionCents(0);
        paymentRepository.save(payment);
    }

    private void recordBookingPayment(Long bookingId, Booking booking, String paymentIntentId, int amountCents) {
        if (amountCents <= 0) {
            return;
        }
        if (paymentRepository.findByBookingId(bookingId).isPresent()) {
            return;
        }
        int commission = 0;
        Walk walk = walkRepository.findById(booking.getWalkId()).orElse(null);
        if (walk != null && "INDEP_GUIDED".equals(walk.getWalkType())) {
            commission = commissionCalculator.commissionCents(amountCents);
        }
        Payment payment = new Payment();
        payment.setUserId(booking.getUserId());
        payment.setBookingId(bookingId);
        payment.setAmountCents(amountCents);
        payment.setPaymentType("BOOKING");
        payment.setStatus("SUCCEEDED");
        if (paymentIntentId != null) {
            payment.setStripePaymentIntent(paymentIntentId);
        }
        payment.setCommissionCents(commission);
        paymentRepository.save(payment);
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> mine() {
        return paymentRepository.findByUserIdOrderByCreatedAtDesc(SecurityUtils.currentUserId()).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> allForAdmin() {
        return paymentRepository.findAll().stream().map(this::toResponse).toList();
    }

    public PaymentResponse toResponse(Payment p) {
        return new PaymentResponse(
                p.getId(),
                p.getBookingId(),
                p.getMembershipId(),
                p.getAmountCents(),
                p.getCurrency(),
                p.getPaymentType(),
                p.getStatus(),
                p.getCreatedAt());
    }
}
