package com.barkwalk.payment.service;

import com.barkwalk.booking.domain.Booking;
import com.barkwalk.booking.repository.BookingRepository;
import com.barkwalk.booking.service.BookingService;
import com.barkwalk.common.SecurityUtils;
import com.barkwalk.membership.domain.Membership;
import com.barkwalk.membership.service.MembershipService;
import com.barkwalk.payment.domain.Payment;
import com.barkwalk.payment.domain.WebhookEvent;
import com.barkwalk.payment.dto.PaymentDtos.PaymentResponse;
import com.barkwalk.payment.dto.PaymentDtos.WebhookAck;
import com.barkwalk.payment.repository.PaymentRepository;
import com.barkwalk.payment.repository.WebhookEventRepository;
import com.barkwalk.walk.domain.Walk;
import com.barkwalk.walk.repository.WalkRepository;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Event;
import com.stripe.net.Webhook;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class PaymentService {
    private static final String PROVIDER = "stripe";
    private static final Set<String> PAYMENT_SUCCESS_EVENTS =
            Set.of("checkout.session.completed", "payment_intent.succeeded");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final WebhookEventRepository webhookEventRepository;
    private final PaymentRepository paymentRepository;
    private final BookingRepository bookingRepository;
    private final WalkRepository walkRepository;
    private final BookingService bookingService;
    private final MembershipService membershipService;
    private final CommissionCalculator commissionCalculator;
    private final String webhookSecret;

    public PaymentService(
            WebhookEventRepository webhookEventRepository,
            PaymentRepository paymentRepository,
            BookingRepository bookingRepository,
            WalkRepository walkRepository,
            BookingService bookingService,
            MembershipService membershipService,
            CommissionCalculator commissionCalculator,
            @Value("${barkwalk.stripe.webhook-secret:}") String webhookSecret) {
        this.webhookEventRepository = webhookEventRepository;
        this.paymentRepository = paymentRepository;
        this.bookingRepository = bookingRepository;
        this.walkRepository = walkRepository;
        this.bookingService = bookingService;
        this.membershipService = membershipService;
        this.commissionCalculator = commissionCalculator;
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

        if (PAYMENT_SUCCESS_EVENTS.contains(event.getType())) {
            JsonNode root = JSON.readTree(rawPayload);
            JsonNode object = root.path("data").path("object");
            // Montant et référence : uniquement l'objet Stripe déjà vérifié, jamais un champ client.
            String paymentRef = stripePaymentRef(object);
            Integer stripeAmountCents = stripeAmountCents(object);
            metadataLong(object, "booking_id").ifPresent(bookingId -> {
                // Confirmation uniquement côté serveur ; jamais via retour navigateur.
                bookingService.confirmPayment(bookingId);
                recordBookingPayment(bookingId, paymentRef, stripeAmountCents);
            });
            metadataLong(object, "membership_id").ifPresent(membershipId -> {
                Membership membership = membershipService.activateOnPayment(membershipId);
                Integer amount = stripeAmountCents != null ? stripeAmountCents : membershipAmountCents(object);
                recordMembershipPayment(membership, paymentRef, amount);
            });
        }
        return new WebhookAck("ok");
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

    private static Integer membershipAmountCents(JsonNode object) {
        JsonNode amountCents = object.path("metadata").path("amount_cents");
        if (!amountCents.isMissingNode() && !amountCents.isNull() && !amountCents.asString().isBlank()) {
            return Integer.valueOf(amountCents.asString());
        }
        return stripeAmountCents(object);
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

    private void recordBookingPayment(Long bookingId, String paymentIntentId, Integer stripeAmountCents) {
        Booking booking = bookingRepository.findById(bookingId).orElse(null);
        if (booking == null) {
            return;
        }
        int amountCents = stripeAmountCents != null ? stripeAmountCents : booking.getPriceCents();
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
