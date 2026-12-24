package com.barkwalk.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barkwalk.booking.domain.Booking;
import com.barkwalk.booking.dto.BookingDtos.BookingResponse;
import com.barkwalk.booking.repository.BookingRepository;
import com.barkwalk.booking.service.BookingService;
import com.barkwalk.common.Role;
import com.barkwalk.membership.domain.Membership;
import com.barkwalk.membership.domain.MembershipPlan;
import com.barkwalk.membership.repository.MembershipPlanRepository;
import com.barkwalk.membership.repository.MembershipRepository;
import com.barkwalk.membership.service.MembershipService;
import com.barkwalk.payment.domain.Payment;
import com.barkwalk.payment.domain.WebhookEvent;
import com.barkwalk.payment.repository.PaymentRepository;
import com.barkwalk.payment.repository.PaymentSessionRepository;
import com.barkwalk.payment.repository.WebhookEventRepository;
import com.barkwalk.support.SecurityTestSupport;
import com.barkwalk.walk.domain.Walk;
import com.barkwalk.walk.repository.WalkRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    private static final String SECRET = "whsec_test_secret";

    @Mock
    private WebhookEventRepository webhookEventRepository;
    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private WalkRepository walkRepository;
    @Mock
    private BookingService bookingService;
    @Mock
    private MembershipService membershipService;
    @Mock
    private MembershipRepository membershipRepository;
    @Mock
    private MembershipPlanRepository membershipPlanRepository;
    @Mock
    private PaymentSessionRepository paymentSessionRepository;
    @Mock
    private CommissionCalculator commissionCalculator;
    @Mock
    private com.barkwalk.payment.stripe.StripeGateway stripeGateway;
    @Mock
    private com.barkwalk.common.AuditService auditService;

    private PaymentService service;

    @BeforeEach
    void setUp() {
        service = newPaymentService(SECRET);
    }

    @AfterEach
    void clear() {
        SecurityTestSupport.clear();
    }

    @Test
    void webhook_rejectedWhenSecretNotConfigured() {
        PaymentService unconfigured = newPaymentService("");
        String payload = checkoutCompleted("evt_1", "42", null);

        assertThatThrownBy(() -> unconfigured.handleWebhook(sign(payload, SECRET), payload))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        verify(bookingService, never()).confirmPayment(any());
    }

    @Test
    void webhook_rejectsMissingSignature() {
        String payload = checkoutCompleted("evt_1", "42", null);

        assertThatThrownBy(() -> service.handleWebhook(null, payload))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        verify(bookingService, never()).confirmPayment(any());
    }

    @Test
    void webhook_rejectsForgedSignature() {
        String payload = checkoutCompleted("evt_1", "42", null);

        assertThatThrownBy(() -> service.handleWebhook(sign(payload, "whsec_attacker"), payload))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        verify(bookingService, never()).confirmPayment(any());
        verify(webhookEventRepository, never()).save(any());
    }

    @Test
    void webhook_rejectsPayloadTamperedAfterSigning() {
        String signature = sign(checkoutCompleted("evt_1", "42", null), SECRET);

        assertThatThrownBy(() -> service.handleWebhook(signature, checkoutCompleted("evt_1", "43", null)))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        verify(bookingService, never()).confirmPayment(any());
    }

    @Test
    void webhook_duplicateEvent() {
        when(webhookEventRepository.existsByProviderAndEventId("stripe", "evt_1")).thenReturn(true);
        String payload = checkoutCompleted("evt_1", "42", null);

        assertThat(service.handleWebhook(sign(payload, SECRET), payload).status()).isEqualTo("duplicate");
        verify(webhookEventRepository, never()).save(any());
        verify(bookingService, never()).confirmPayment(any());
    }

    @Test
    void webhook_confirmsBookingAndRecordsIndepCommission() {
        when(webhookEventRepository.existsByProviderAndEventId("stripe", "evt_2")).thenReturn(false);
        when(webhookEventRepository.save(any(WebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        when(bookingService.confirmPayment(42L))
                .thenReturn(new BookingResponse(
                        42L, 1L, 2L, "CONFIRMED", 2000, true, Instant.now(), null, false, false,
                        null, null, null, null, null, null, null));

        Booking booking = new Booking();
        booking.setUserId(9L);
        booking.setWalkId(1L);
        booking.setPriceCents(2000);
        booking.setStatus("PENDING_PAYMENT");
        when(bookingRepository.findById(42L)).thenReturn(Optional.of(booking));
        when(paymentRepository.findByBookingId(42L)).thenReturn(Optional.empty());
        when(paymentSessionRepository.findByStripeSessionId("cs_test")).thenReturn(Optional.empty());

        Walk walk = new Walk();
        walk.setWalkType("INDEP_GUIDED");
        when(walkRepository.findById(1L)).thenReturn(Optional.of(walk));
        when(commissionCalculator.commissionCents(2000)).thenReturn(300);
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        String payload = checkoutCompleted("evt_2", "42", null);
        assertThat(service.handleWebhook(sign(payload, SECRET), payload).status()).isEqualTo("ok");
        verify(bookingService).confirmPayment(42L);

        ArgumentCaptor<Payment> captor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(captor.capture());
        assertThat(captor.getValue().getCommissionCents()).isEqualTo(300);
        assertThat(captor.getValue().getAmountCents()).isEqualTo(2000);
        assertThat(captor.getValue().getStripePaymentIntent()).isEqualTo("pi_test");
    }

    @Test
    void webhook_expiredSessionReleasesPendingBooking() {
        when(webhookEventRepository.existsByProviderAndEventId("stripe", "evt_3")).thenReturn(false);
        when(webhookEventRepository.save(any(WebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentSessionRepository.findByStripeSessionId("cs_test")).thenReturn(Optional.empty());
        String payload = event("evt_3", "checkout.session.expired", "42", null);

        assertThat(service.handleWebhook(sign(payload, SECRET), payload).status()).isEqualTo("ok");
        verify(bookingService).expirePendingPayment(42L);
        verify(bookingService, never()).confirmPayment(any());
    }

    @Test
    void webhook_ignoresUnknownEventTypes() {
        when(webhookEventRepository.existsByProviderAndEventId("stripe", "evt_unknown")).thenReturn(false);
        when(webhookEventRepository.save(any(WebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        String payload = "{\"id\":\"evt_unknown\",\"object\":\"event\",\"type\":\"customer.created\","
                + "\"data\":{\"object\":{\"id\":\"cus_1\"}}}";

        assertThat(service.handleWebhook(sign(payload, SECRET), payload).status()).isEqualTo("ok");
        verify(bookingService, never()).confirmPayment(any());
        verify(bookingService, never()).expirePendingPayment(any());
    }

    @Test
    void webhook_skipsMismatchedAmount() {
        when(webhookEventRepository.existsByProviderAndEventId("stripe", "evt_amt")).thenReturn(false);
        when(webhookEventRepository.save(any(WebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        Booking booking = new Booking();
        booking.setUserId(9L);
        booking.setWalkId(1L);
        booking.setPriceCents(2000);
        booking.setStatus("PENDING_PAYMENT");
        when(bookingRepository.findById(42L)).thenReturn(Optional.of(booking));

        String payload = "{\"id\":\"evt_amt\",\"object\":\"event\",\"type\":\"checkout.session.completed\","
                + "\"data\":{\"object\":{\"id\":\"cs_amt\",\"object\":\"checkout.session\","
                + "\"payment_status\":\"paid\",\"payment_intent\":\"pi_amt\",\"amount_total\":1500,"
                + "\"currency\":\"eur\",\"metadata\":{\"booking_id\":\"42\"}}}}";
        when(paymentRepository.findByStripePaymentIntent("pi_amt")).thenReturn(Optional.empty());
        when(paymentRepository.findByBookingId(42L)).thenReturn(Optional.empty());
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        setId(booking, 42L);
        assertThat(service.handleWebhook(sign(payload, SECRET), payload).status()).isEqualTo("ok");
        verify(bookingService, never()).confirmPayment(any());
        verify(stripeGateway).refundPaymentIntent("pi_amt", "refund-booking-42");
    }

    @Test
    void webhook_ignoresCompletedSessionThatIsNotPaid() {
        when(webhookEventRepository.existsByProviderAndEventId("stripe", "evt_unpaid")).thenReturn(false);
        when(webhookEventRepository.save(any(WebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        String payload = "{\"id\":\"evt_unpaid\",\"object\":\"event\",\"type\":\"checkout.session.completed\","
                + "\"data\":{\"object\":{\"id\":\"cs_unpaid\",\"object\":\"checkout.session\","
                + "\"payment_status\":\"unpaid\",\"amount_total\":2000,\"currency\":\"eur\","
                + "\"metadata\":{\"booking_id\":\"42\"}}}}";
        assertThat(service.handleWebhook(sign(payload, SECRET), payload).status()).isEqualTo("ok");
        verify(bookingService, never()).confirmPayment(any());
    }

    @Test
    void webhook_activatesMembershipAndRecordsPayment() {
        when(webhookEventRepository.existsByProviderAndEventId("stripe", "evt_m")).thenReturn(false);
        when(webhookEventRepository.save(any(WebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));

        Membership membership = membership(5L, 3L, "INCOMPLETE");
        when(membershipRepository.findById(5L)).thenReturn(Optional.of(membership));
        when(membershipPlanRepository.findById(3L)).thenReturn(Optional.of(plan(3L, 4900)));
        when(membershipService.activateOnPayment(5L)).thenReturn(membership);
        when(paymentRepository.findByMembershipId(5L)).thenReturn(Optional.empty());
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentSessionRepository.findByStripeSessionId("cs_test")).thenReturn(Optional.empty());

        String payload = checkoutCompleted("evt_m", null, "5");
        assertThat(service.handleWebhook(sign(payload, SECRET), payload).status()).isEqualTo("ok");

        ArgumentCaptor<Payment> captor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(captor.capture());
        assertThat(captor.getValue().getPaymentType()).isEqualTo("MEMBERSHIP");
        assertThat(captor.getValue().getAmountCents()).isEqualTo(4900);
        assertThat(captor.getValue().getMembershipId()).isEqualTo(5L);
    }

    @Test
    void webhook_usesPaymentIntentAmountWhenSessionTotalMissing() {
        when(webhookEventRepository.existsByProviderAndEventId("stripe", "evt_pi")).thenReturn(false);
        when(webhookEventRepository.save(any(WebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        when(bookingService.confirmPayment(42L))
                .thenReturn(new BookingResponse(
                        42L, 1L, 2L, "CONFIRMED", 1800, true, Instant.now(), null, false, false,
                        null, null, null, null, null, null, null));
        Booking booking = new Booking();
        booking.setUserId(9L);
        booking.setWalkId(1L);
        booking.setPriceCents(1800);
        booking.setStatus("PENDING_PAYMENT");
        when(bookingRepository.findById(42L)).thenReturn(Optional.of(booking));
        when(paymentRepository.findByBookingId(42L)).thenReturn(Optional.empty());
        when(walkRepository.findById(1L)).thenReturn(Optional.empty());
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        String payload = "{\"id\":\"evt_pi\",\"object\":\"event\",\"type\":\"payment_intent.succeeded\","
                + "\"data\":{\"object\":{\"id\":\"pi_only\",\"object\":\"payment_intent\",\"amount\":1800,"
                + "\"currency\":\"eur\",\"metadata\":{\"booking_id\":\"42\"}}}}";
        assertThat(service.handleWebhook(sign(payload, SECRET), payload).status()).isEqualTo("ok");

        ArgumentCaptor<Payment> captor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(captor.capture());
        assertThat(captor.getValue().getAmountCents()).isEqualTo(1800);
        assertThat(captor.getValue().getStripePaymentIntent()).isEqualTo("pi_only");
    }

    @Test
    void webhook_skipsWhenStripeAmountMissing() {
        when(webhookEventRepository.existsByProviderAndEventId("stripe", "evt_fallback")).thenReturn(false);
        when(webhookEventRepository.save(any(WebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        Booking booking = new Booking();
        booking.setUserId(9L);
        booking.setWalkId(1L);
        booking.setPriceCents(2000);
        booking.setStatus("PENDING_PAYMENT");
        when(bookingRepository.findById(42L)).thenReturn(Optional.of(booking));

        String payload = "{\"id\":\"evt_fallback\",\"object\":\"event\",\"type\":\"checkout.session.completed\","
                + "\"data\":{\"object\":{\"id\":\"cs_fallback\",\"object\":\"checkout.session\","
                + "\"payment_status\":\"paid\",\"currency\":\"eur\",\"metadata\":{\"booking_id\":\"42\"}}}}";
        assertThat(service.handleWebhook(sign(payload, SECRET), payload).status()).isEqualTo("ok");
        verify(bookingService, never()).confirmPayment(any());
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void webhook_skipsPaymentWhenBookingMissing() {
        when(webhookEventRepository.existsByProviderAndEventId("stripe", "evt_missing")).thenReturn(false);
        when(webhookEventRepository.save(any(WebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        when(bookingRepository.findById(42L)).thenReturn(Optional.empty());
        when(paymentRepository.findByStripePaymentIntent("pi_test")).thenReturn(Optional.empty());

        String payload = checkoutCompleted("evt_missing", "42", null);
        assertThat(service.handleWebhook(sign(payload, SECRET), payload).status()).isEqualTo("ok");
        verify(bookingService, never()).confirmPayment(any());
        verify(stripeGateway).refundPaymentIntent("pi_test", "refund-booking-42");
    }

    @Test
    void webhook_doesNotConfirmCancelledBooking() {
        when(webhookEventRepository.existsByProviderAndEventId("stripe", "evt_closed")).thenReturn(false);
        when(webhookEventRepository.save(any(WebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        Booking booking = new Booking();
        setId(booking, 42L);
        booking.setUserId(9L);
        booking.setStatus("CANCELLED_FREE");
        booking.setPriceCents(2000);
        when(bookingRepository.findById(42L)).thenReturn(Optional.of(booking));
        when(paymentRepository.findByStripePaymentIntent("pi_test")).thenReturn(Optional.empty());
        when(paymentRepository.findByBookingId(42L)).thenReturn(Optional.empty());
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        String payload = checkoutCompleted("evt_closed", "42", null);
        assertThat(service.handleWebhook(sign(payload, SECRET), payload).status()).isEqualTo("ok");
        verify(bookingService, never()).confirmPayment(any());
        verify(stripeGateway).refundPaymentIntent("pi_test", "refund-booking-42");
        assertThat(booking.getStatus()).isEqualTo("CANCELLED_FREE");
    }

    @Test
    void webhook_replayedClosedBookingDoesNotRefundTwice() {
        when(webhookEventRepository.existsByProviderAndEventId("stripe", "evt_closed")).thenReturn(true);
        String payload = checkoutCompleted("evt_closed", "42", null);
        assertThat(service.handleWebhook(sign(payload, SECRET), payload).status()).isEqualTo("duplicate");
        verify(stripeGateway, never()).refundPaymentIntent(any(), any());
    }

    @Test
    void webhook_confirmedBookingDuplicateDoesNotRefund() {
        when(webhookEventRepository.existsByProviderAndEventId("stripe", "evt_dup_confirm")).thenReturn(false);
        when(webhookEventRepository.save(any(WebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        Booking booking = new Booking();
        setId(booking, 42L);
        booking.setStatus("CONFIRMED");
        booking.setPriceCents(2000);
        when(bookingRepository.findById(42L)).thenReturn(Optional.of(booking));
        when(paymentSessionRepository.findByStripeSessionId("cs_test")).thenReturn(Optional.empty());
        Payment recorded = new Payment();
        recorded.setBookingId(42L);
        recorded.setStripePaymentIntent("pi_test");
        when(paymentRepository.findByBookingId(42L)).thenReturn(Optional.of(recorded));

        String payload = checkoutCompleted("evt_dup_confirm", "42", null);
        assertThat(service.handleWebhook(sign(payload, SECRET), payload).status()).isEqualTo("ok");
        verify(stripeGateway, never()).refundPaymentIntent(any(), any());
        verify(bookingService, never()).confirmPayment(any());
        verify(auditService, never()).log(any(), any(), any(), any(), any());
    }

    // Un second PaymentIntent sur une réservation confirmée est remboursé une seule fois.
    @Test
    void webhook_secondPaymentIntentOnConfirmedBookingIsRefundedOnce() {
        when(webhookEventRepository.existsByProviderAndEventId("stripe", "evt_second_pi")).thenReturn(false);
        when(webhookEventRepository.save(any(WebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        Booking booking = new Booking();
        setId(booking, 42L);
        booking.setStatus("CONFIRMED");
        booking.setPriceCents(2000);
        when(bookingRepository.findById(42L)).thenReturn(Optional.of(booking));
        when(paymentSessionRepository.findByStripeSessionId("cs_test")).thenReturn(Optional.empty());
        Payment recorded = new Payment();
        recorded.setBookingId(42L);
        recorded.setStripePaymentIntent("pi_test");
        when(paymentRepository.findByBookingId(42L)).thenReturn(Optional.of(recorded));
        when(paymentRepository.findByStripePaymentIntent("pi_other")).thenReturn(Optional.empty());

        String payload = "{\"id\":\"evt_second_pi\",\"object\":\"event\",\"type\":\"checkout.session.completed\","
                + "\"data\":{\"object\":{\"id\":\"cs_test\",\"object\":\"checkout.session\","
                + "\"payment_status\":\"paid\",\"payment_intent\":\"pi_other\",\"amount_total\":2000,"
                + "\"currency\":\"eur\",\"metadata\":{\"booking_id\":\"42\"}}}}";
        assertThat(service.handleWebhook(sign(payload, SECRET), payload).status()).isEqualTo("ok");
        verify(stripeGateway).refundPaymentIntent("pi_other", "refund-booking-42-pi_other");
        verify(auditService).log(null, "PAYMENT_AUTO_REFUND", "booking", 42L, "duplicate_payment");

        when(webhookEventRepository.existsByProviderAndEventId("stripe", "evt_second_pi")).thenReturn(true);
        assertThat(service.handleWebhook(sign(payload, SECRET), payload).status()).isEqualTo("duplicate");
        verify(stripeGateway).refundPaymentIntent("pi_other", "refund-booking-42-pi_other");
    }

    // Sans PaymentIntent enregistré, le premier événement encore en cours ne déclenche pas de remboursement.
    @Test
    void webhook_confirmedBookingWithoutRecordedIntentDoesNotRefund() {
        when(webhookEventRepository.existsByProviderAndEventId("stripe", "evt_no_pi")).thenReturn(false);
        when(webhookEventRepository.save(any(WebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        Booking booking = new Booking();
        setId(booking, 42L);
        booking.setStatus("CONFIRMED");
        booking.setPriceCents(2000);
        when(bookingRepository.findById(42L)).thenReturn(Optional.of(booking));
        when(paymentSessionRepository.findByStripeSessionId("cs_test")).thenReturn(Optional.empty());
        Payment recorded = new Payment();
        recorded.setBookingId(42L);
        when(paymentRepository.findByBookingId(42L)).thenReturn(Optional.of(recorded));

        String payload = checkoutCompleted("evt_no_pi", "42", null);
        assertThat(service.handleWebhook(sign(payload, SECRET), payload).status()).isEqualTo("ok");
        verify(stripeGateway, never()).refundPaymentIntent(any(), any());
    }

    // Un second PaymentIntent sur une adhésion déjà active est remboursé.
    @Test
    void webhook_secondPaymentIntentOnActiveMembershipIsRefunded() {
        when(webhookEventRepository.existsByProviderAndEventId("stripe", "evt_m_dup")).thenReturn(false);
        when(webhookEventRepository.save(any(WebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        Membership membership = membership(5L, 3L, "ACTIVE");
        when(membershipRepository.findById(5L)).thenReturn(Optional.of(membership));
        when(paymentSessionRepository.findByStripeSessionId("cs_test")).thenReturn(Optional.empty());
        Payment recorded = new Payment();
        recorded.setMembershipId(5L);
        recorded.setStripePaymentIntent("pi_test");
        when(paymentRepository.findByMembershipId(5L)).thenReturn(Optional.of(recorded));
        when(paymentRepository.findByStripePaymentIntent("pi_other")).thenReturn(Optional.empty());

        String payload = "{\"id\":\"evt_m_dup\",\"object\":\"event\",\"type\":\"checkout.session.completed\","
                + "\"data\":{\"object\":{\"id\":\"cs_test\",\"object\":\"checkout.session\","
                + "\"payment_status\":\"paid\",\"payment_intent\":\"pi_other\",\"amount_total\":4900,"
                + "\"currency\":\"eur\",\"metadata\":{\"membership_id\":\"5\"}}}}";
        assertThat(service.handleWebhook(sign(payload, SECRET), payload).status()).isEqualTo("ok");
        verify(stripeGateway).refundPaymentIntent("pi_other", "refund-membership-5-pi_other");
        verify(auditService).log(null, "PAYMENT_AUTO_REFUND", "membership", 5L, "duplicate_payment");
    }

    @Test
    void webhook_refundFailurePropagates() {
        when(webhookEventRepository.existsByProviderAndEventId("stripe", "evt_fail")).thenReturn(false);
        when(webhookEventRepository.save(any(WebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        Booking booking = new Booking();
        setId(booking, 42L);
        booking.setStatus("CANCELLED_FREE");
        booking.setPriceCents(2000);
        when(bookingRepository.findById(42L)).thenReturn(Optional.of(booking));
        when(paymentRepository.findByStripePaymentIntent("pi_test")).thenReturn(Optional.empty());
        org.mockito.Mockito.doThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Paiement indisponible"))
                .when(stripeGateway)
                .refundPaymentIntent("pi_test", "refund-booking-42");

        String payload = checkoutCompleted("evt_fail", "42", null);
        assertThatThrownBy(() -> service.handleWebhook(sign(payload, SECRET), payload))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_GATEWAY);
    }

    @Test
    void webhook_skipsExistingBookingPayment() {
        when(webhookEventRepository.existsByProviderAndEventId("stripe", "evt_4")).thenReturn(false);
        when(webhookEventRepository.save(any(WebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        Booking booking = new Booking();
        booking.setUserId(9L);
        booking.setWalkId(1L);
        booking.setPriceCents(2000);
        booking.setStatus("CONFIRMED");
        when(bookingRepository.findById(42L)).thenReturn(Optional.of(booking));
        when(paymentSessionRepository.findByStripeSessionId("cs_test")).thenReturn(Optional.empty());

        String payload = checkoutCompleted("evt_4", "42", null);
        assertThat(service.handleWebhook(sign(payload, SECRET), payload).status()).isEqualTo("ok");
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void mine_listsSanitizedPayments() {
        SecurityTestSupport.authenticate(9L, "u@example.com", Role.USER);
        Payment payment = new Payment();
        payment.setUserId(9L);
        payment.setAmountCents(1000);
        payment.setPaymentType("BOOKING");
        payment.setStatus("SUCCEEDED");
        payment.setStripePaymentIntent("pi_secret");
        payment.setCommissionCents(100);
        when(paymentRepository.findByUserIdOrderByCreatedAtDesc(9L)).thenReturn(List.of(payment));
        var responses = service.mine();
        assertThat(responses).hasSize(1);
        assertThat(responses.getFirst().amountCents()).isEqualTo(1000);
    }

    @Test
    void allForAdmin_mapsPayments() {
        Payment payment = new Payment();
        payment.setAmountCents(500);
        payment.setPaymentType("BOOKING");
        payment.setStatus("SUCCEEDED");
        when(paymentRepository.findAll()).thenReturn(List.of(payment));
        assertThat(service.allForAdmin()).hasSize(1);
        assertThat(service.allForAdmin().getFirst().amountCents()).isEqualTo(500);
    }

    private PaymentService newPaymentService(String secret) {
        return new PaymentService(
                webhookEventRepository,
                paymentRepository,
                paymentSessionRepository,
                bookingRepository,
                walkRepository,
                bookingService,
                membershipService,
                membershipRepository,
                membershipPlanRepository,
                commissionCalculator,
                stripeGateway,
                auditService,
                secret);
    }

    private static String checkoutCompleted(String eventId, String bookingId, String membershipId) {
        return event(eventId, "checkout.session.completed", bookingId, membershipId);
    }

    private static String event(String eventId, String type, String bookingId, String membershipId) {
        String metadata;
        if (bookingId != null) {
            metadata = "\"booking_id\":\"" + bookingId + "\"";
        } else {
            metadata = "\"membership_id\":\"" + membershipId + "\",\"amount_cents\":\"4900\"";
        }
        return "{\"id\":\"" + eventId + "\",\"object\":\"event\",\"type\":\"" + type
                + "\",\"data\":{\"object\":{\"id\":\"cs_test\",\"object\":\"checkout.session\","
                + "\"payment_status\":\"paid\",\"payment_intent\":\"pi_test\",\"amount_total\":"
                + (bookingId != null ? "2000" : "4900")
                + ",\"currency\":\"eur\",\"metadata\":{"
                + metadata + "}}}}";
    }

    private static Membership membership(long id, long planId, String status) {
        Membership membership = new Membership();
        setId(membership, id);
        membership.setUserId(9L);
        membership.setPlanId(planId);
        membership.setStatus(status);
        return membership;
    }

    private static MembershipPlan plan(long id, int priceCents) {
        MembershipPlan plan = new MembershipPlan();
        setId(plan, id);
        try {
            var price = MembershipPlan.class.getDeclaredField("priceCents");
            price.setAccessible(true);
            price.set(plan, priceCents);
            var currency = MembershipPlan.class.getDeclaredField("currency");
            currency.setAccessible(true);
            currency.set(plan, "EUR");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return plan;
    }

    // Reproduit l'en-tête Stripe-Signature : t=<ts>,v1=HMAC_SHA256(secret, "<ts>.<payload>").
    private static String sign(String payload, String secret) {
        try {
            long timestamp = Instant.now().getEpochSecond();
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal((timestamp + "." + payload).getBytes(StandardCharsets.UTF_8));
            return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void setId(Object entity, long id) {
        try {
            var f = entity.getClass().getDeclaredField("id");
            f.setAccessible(true);
            f.set(entity, id);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
