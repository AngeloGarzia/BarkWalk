package com.barkwalk.payment.service;

import com.barkwalk.booking.domain.Booking;
import com.barkwalk.common.AuditService;
import com.barkwalk.payment.domain.Payment;
import com.barkwalk.payment.repository.PaymentRepository;
import com.barkwalk.payment.stripe.StripeGateway;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Remboursement Stripe d'une réservation payée. Un échec laisse REFUND_PENDING, jamais une annulation muette.
@Service
public class PaymentRefundService {
    private static final Logger log = LoggerFactory.getLogger(PaymentRefundService.class);
    static final int MAX_ATTEMPTS = 5;

    private final PaymentRepository paymentRepository;
    private final StripeGateway stripeGateway;
    private final AuditService auditService;

    public PaymentRefundService(
            PaymentRepository paymentRepository, StripeGateway stripeGateway, AuditService auditService) {
        this.paymentRepository = paymentRepository;
        this.stripeGateway = stripeGateway;
        this.auditService = auditService;
    }

    @Transactional
    public void refundFully(Booking booking, String reason) {
        if (booking == null || !booking.isPaymentRequired() || booking.getPriceCents() <= 0) {
            return;
        }
        paymentRepository.findByBookingId(booking.getId()).ifPresent(payment -> attempt(payment, reason));
    }

    @Transactional
    public int retryPendingRefunds() {
        int processed = 0;
        for (Payment payment : paymentRepository.findByStatus("REFUND_PENDING")) {
            if (payment.getRefundAttempts() >= MAX_ATTEMPTS) {
                if (payment.getRefundAttempts() == MAX_ATTEMPTS) {
                    auditService.log(
                            null,
                            "PAYMENT_REFUND_ALERT",
                            "payment",
                            payment.getId(),
                            "refund_attempts_exhausted");
                    payment.setRefundAttempts(MAX_ATTEMPTS + 1);
                    paymentRepository.save(payment);
                }
                continue;
            }
            attempt(payment, payment.getRefundReason() == null ? "refund_retry" : payment.getRefundReason());
            processed++;
        }
        return processed;
    }

    private void attempt(Payment payment, String reason) {
        if (payment.getRefundedAt() != null || "REFUNDED".equals(payment.getStatus())) {
            return;
        }
        String paymentIntentId = payment.getStripePaymentIntent();
        Long bookingId = payment.getBookingId();
        if (paymentIntentId == null || paymentIntentId.isBlank() || bookingId == null) {
            markPending(payment, reason);
            return;
        }
        try {
            stripeGateway.refundPaymentIntent(paymentIntentId, "refund-booking-" + bookingId);
            payment.setStatus("REFUNDED");
            payment.setRefundAmountCents(payment.getAmountCents());
            payment.setRefundedAt(Instant.now());
            payment.setRefundReason(reason);
            payment.setRefundProviderId(paymentIntentId);
            paymentRepository.save(payment);
            auditService.log(null, "PAYMENT_REFUND", "booking", bookingId, reason);
        } catch (RuntimeException ex) {
            log.warn("Stripe refund failed for booking id={}", bookingId);
            markPending(payment, reason);
        }
    }

    private void markPending(Payment payment, String reason) {
        payment.setStatus("REFUND_PENDING");
        payment.setRefundReason(reason);
        payment.setRefundAttempts(payment.getRefundAttempts() + 1);
        paymentRepository.save(payment);
        auditService.log(null, "PAYMENT_REFUND_PENDING", "booking", payment.getBookingId(), reason);
        if (payment.getRefundAttempts() >= MAX_ATTEMPTS) {
            auditService.log(null, "PAYMENT_REFUND_ALERT", "payment", payment.getId(), "refund_attempts_exhausted");
            payment.setRefundAttempts(MAX_ATTEMPTS + 1);
            paymentRepository.save(payment);
        }
    }
}
