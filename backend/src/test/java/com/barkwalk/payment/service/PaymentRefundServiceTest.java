package com.barkwalk.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barkwalk.booking.domain.Booking;
import com.barkwalk.common.AuditService;
import com.barkwalk.payment.domain.Payment;
import com.barkwalk.payment.repository.PaymentRepository;
import com.barkwalk.payment.stripe.StripeGateway;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class PaymentRefundServiceTest {

    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private StripeGateway stripeGateway;
    @Mock
    private AuditService auditService;

    @InjectMocks
    private PaymentRefundService paymentRefundService;

    @Test
    void refundFully_marksPaymentRefunded() {
        Booking booking = paidBooking();
        Payment payment = paidPayment();
        when(paymentRepository.findByBookingId(8L)).thenReturn(Optional.of(payment));
        when(paymentRepository.save(payment)).thenReturn(payment);

        paymentRefundService.refundFully(booking, "cancelled_free");

        verify(stripeGateway).refundPaymentIntent("pi_paid", "refund-booking-8");
        assertThat(payment.getStatus()).isEqualTo("REFUNDED");
        assertThat(payment.getRefundAmountCents()).isEqualTo(2000);
    }

    @Test
    void refundFully_marksPendingWhenStripeFails() {
        Booking booking = paidBooking();
        Payment payment = paidPayment();
        when(paymentRepository.findByBookingId(8L)).thenReturn(Optional.of(payment));
        when(paymentRepository.save(payment)).thenReturn(payment);
        doThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Paiement indisponible"))
                .when(stripeGateway)
                .refundPaymentIntent("pi_paid", "refund-booking-8");

        paymentRefundService.refundFully(booking, "cancelled_free");

        assertThat(payment.getStatus()).isEqualTo("REFUND_PENDING");
        assertThat(payment.getRefundAttempts()).isEqualTo(1);
        verify(auditService).log(null, "PAYMENT_REFUND_PENDING", "booking", 8L, "cancelled_free");
    }

    @Test
    void retryPendingRefunds_refundsWhenStripeRecovers() {
        Payment payment = paidPayment();
        payment.setStatus("REFUND_PENDING");
        payment.setRefundAttempts(1);
        payment.setRefundReason("cancelled_free");
        when(paymentRepository.findByStatus("REFUND_PENDING")).thenReturn(List.of(payment));
        when(paymentRepository.save(payment)).thenReturn(payment);

        paymentRefundService.retryPendingRefunds();

        verify(stripeGateway).refundPaymentIntent("pi_paid", "refund-booking-8");
        assertThat(payment.getStatus()).isEqualTo("REFUNDED");
    }

    @Test
    void refundFully_skipsUnpaidOrAlreadyRefunded() {
        paymentRefundService.refundFully(null, "cancelled_free");
        Booking unpaid = paidBooking();
        unpaid.setPaymentRequired(false);
        paymentRefundService.refundFully(unpaid, "cancelled_free");
        Booking free = paidBooking();
        free.setPriceCents(0);
        paymentRefundService.refundFully(free, "cancelled_free");

        Payment refunded = paidPayment();
        refunded.setStatus("REFUNDED");
        refunded.setRefundedAt(java.time.Instant.now());
        when(paymentRepository.findByBookingId(8L)).thenReturn(Optional.of(refunded));
        paymentRefundService.refundFully(paidBooking(), "cancelled_free");

        verify(stripeGateway, never()).refundPaymentIntent(any(), any());
    }

    @Test
    void refundFully_marksPendingWhenPaymentIntentMissing() {
        Payment payment = paidPayment();
        payment.setStripePaymentIntent(null);
        when(paymentRepository.findByBookingId(8L)).thenReturn(Optional.of(payment));
        when(paymentRepository.save(payment)).thenReturn(payment);

        paymentRefundService.refundFully(paidBooking(), "cancelled_free");

        assertThat(payment.getStatus()).isEqualTo("REFUND_PENDING");
        verify(stripeGateway, never()).refundPaymentIntent(any(), any());
    }

    @Test
    void retryPendingRefunds_usesDefaultReasonAndSkipsAlreadyAlerted() {
        Payment pending = paidPayment();
        pending.setStatus("REFUND_PENDING");
        pending.setRefundAttempts(1);
        pending.setRefundReason(null);
        Payment alerted = paidPayment();
        setId(alerted, 4L);
        alerted.setStatus("REFUND_PENDING");
        alerted.setRefundAttempts(6);
        when(paymentRepository.findByStatus("REFUND_PENDING")).thenReturn(List.of(pending, alerted));
        when(paymentRepository.save(pending)).thenReturn(pending);

        int processed = paymentRefundService.retryPendingRefunds();

        assertThat(processed).isEqualTo(1);
        verify(stripeGateway).refundPaymentIntent("pi_paid", "refund-booking-8");
        verify(auditService, never()).log(null, "PAYMENT_REFUND_ALERT", "payment", 4L, "refund_attempts_exhausted");
    }

    @Test
    void retryPendingRefunds_alertsAfterFiveAttempts() {
        Payment payment = paidPayment();
        payment.setStatus("REFUND_PENDING");
        payment.setRefundAttempts(5);
        when(paymentRepository.findByStatus("REFUND_PENDING")).thenReturn(List.of(payment));
        when(paymentRepository.save(payment)).thenReturn(payment);

        paymentRefundService.retryPendingRefunds();

        verify(stripeGateway, never()).refundPaymentIntent(any(), any());
        verify(auditService).log(null, "PAYMENT_REFUND_ALERT", "payment", 3L, "refund_attempts_exhausted");
    }

    private static Booking paidBooking() {
        Booking booking = new Booking();
        setId(booking, 8L);
        booking.setPaymentRequired(true);
        booking.setPriceCents(2000);
        return booking;
    }

    private static Payment paidPayment() {
        Payment payment = new Payment();
        setId(payment, 3L);
        payment.setBookingId(8L);
        payment.setAmountCents(2000);
        payment.setStatus("SUCCEEDED");
        payment.setStripePaymentIntent("pi_paid");
        return payment;
    }

    private static void setId(Object entity, long id) {
        try {
            var field = entity.getClass().getDeclaredField("id");
            field.setAccessible(true);
            field.set(entity, id);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
