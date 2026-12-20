package com.barkwalk.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barkwalk.auth.AppPublicUrlProperties;
import com.barkwalk.auth.EmailVerificationService;
import com.barkwalk.booking.domain.Booking;
import com.barkwalk.booking.repository.BookingRepository;
import com.barkwalk.common.Role;
import com.barkwalk.payment.domain.Payment;
import com.barkwalk.payment.domain.PaymentSession;
import com.barkwalk.payment.repository.PaymentRepository;
import com.barkwalk.payment.repository.PaymentSessionRepository;
import com.barkwalk.payment.stripe.CheckoutSessionCreate;
import com.barkwalk.payment.stripe.CheckoutSessionCreated;
import com.barkwalk.payment.stripe.StripeGateway;
import com.barkwalk.support.SecurityTestSupport;
import com.barkwalk.walk.domain.Walk;
import com.barkwalk.walk.repository.WalkRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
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
class CheckoutServiceTest {

    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private WalkRepository walkRepository;
    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private PaymentSessionRepository paymentSessionRepository;
    @Mock
    private StripeGateway stripeGateway;
    @Mock
    private EmailVerificationService emailVerificationService;
    @Mock
    private com.barkwalk.membership.repository.MembershipPlanRepository membershipPlanRepository;
    @Mock
    private com.barkwalk.membership.repository.MembershipRepository membershipRepository;
    @Mock
    private com.barkwalk.user.repository.UserRepository userRepository;

    private CheckoutService checkoutService;

    @BeforeEach
    void setUp() {
        AppPublicUrlProperties urls = new AppPublicUrlProperties();
        urls.setPublicUrl("http://localhost:4200");
        checkoutService = new CheckoutService(
                bookingRepository,
                walkRepository,
                paymentRepository,
                paymentSessionRepository,
                stripeGateway,
                emailVerificationService,
                urls,
                membershipPlanRepository,
                membershipRepository,
                userRepository,
                30);
        SecurityTestSupport.authenticate(9L, "u@example.com", Role.USER);
    }

    @AfterEach
    void clear() {
        SecurityTestSupport.clear();
    }

    @Test
    void startBookingCheckout_hidesForeignBooking() {
        Booking booking = pendingBooking(42L, 8L, 2000);
        when(bookingRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> checkoutService.startBookingCheckout(42L))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        verify(stripeGateway, never()).createCheckoutSession(any());
    }

    @Test
    void startBookingCheckout_rejectsNonPendingStatus() {
        Booking booking = pendingBooking(42L, 9L, 2000);
        booking.setStatus("CONFIRMED");
        when(bookingRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> checkoutService.startBookingCheckout(42L))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void startBookingCheckout_readsAmountFromDatabase() {
        Booking booking = pendingBooking(42L, 9L, 1800);
        when(bookingRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(booking));
        when(paymentRepository.findByBookingId(42L)).thenReturn(Optional.empty());
        when(paymentSessionRepository.findByBookingIdOrderByAttemptDesc(42L)).thenReturn(List.of());
        Walk walk = new Walk();
        walk.setTitle("Parc");
        walk.setStartsAt(Instant.parse("2026-06-01T08:00:00Z"));
        when(walkRepository.findById(1L)).thenReturn(Optional.of(walk));
        when(stripeGateway.createCheckoutSession(any()))
                .thenReturn(new CheckoutSessionCreated("cs_1", "https://checkout.stripe.test/cs_1", Instant.now().plusSeconds(1800)));
        when(paymentSessionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(bookingRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var response = checkoutService.startBookingCheckout(42L);

        assertThat(response.url()).isEqualTo("https://checkout.stripe.test/cs_1");
        ArgumentCaptor<CheckoutSessionCreate> captor = ArgumentCaptor.forClass(CheckoutSessionCreate.class);
        verify(stripeGateway).createCheckoutSession(captor.capture());
        assertThat(captor.getValue().amountCents()).isEqualTo(1800);
        assertThat(captor.getValue().currency()).isEqualTo("eur");
        assertThat(captor.getValue().idempotencyKey()).isEqualTo("booking-42-1");
        assertThat(captor.getValue().successUrl()).isEqualTo("http://localhost:4200/paiement/succes?booking=42");
        assertThat(captor.getValue().cancelUrl()).isEqualTo("http://localhost:4200/paiement/annule?booking=42");
        assertThat(captor.getValue().metadata()).containsEntry("booking_id", "42");
        assertThat(captor.getValue().productName()).contains("Parc");
        assertThat(captor.getValue().productName()).doesNotContain("u@example.com");
    }

    @Test
    void startBookingCheckout_reusesOpenSession() {
        Booking booking = pendingBooking(42L, 9L, 2000);
        when(bookingRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(booking));
        when(paymentRepository.findByBookingId(42L)).thenReturn(Optional.empty());
        PaymentSession open = new PaymentSession();
        open.setStatus("OPEN");
        open.setAttempt(1);
        open.setCheckoutUrl("https://checkout.stripe.test/reuse");
        open.setExpiresAt(Instant.now().plus(20, ChronoUnit.MINUTES));
        when(paymentSessionRepository.findByBookingIdOrderByAttemptDesc(42L)).thenReturn(List.of(open));

        assertThat(checkoutService.startBookingCheckout(42L).url()).isEqualTo("https://checkout.stripe.test/reuse");
        verify(stripeGateway, never()).createCheckoutSession(any());
    }

    @Test
    void startBookingCheckout_rejectsFourthAttempt() {
        Booking booking = pendingBooking(42L, 9L, 2000);
        when(bookingRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(booking));
        when(paymentRepository.findByBookingId(42L)).thenReturn(Optional.empty());
        PaymentSession last = new PaymentSession();
        last.setStatus("EXPIRED");
        last.setAttempt(3);
        last.setExpiresAt(Instant.now().minusSeconds(10));
        when(paymentSessionRepository.findByBookingIdOrderByAttemptDesc(42L)).thenReturn(List.of(last));

        assertThatThrownBy(() -> checkoutService.startBookingCheckout(42L))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        verify(stripeGateway, never()).createCheckoutSession(any());
    }

    @Test
    void startMembershipCheckout_reusesIncompleteAndReadsPlanPrice() {
        com.barkwalk.membership.domain.MembershipPlan plan = new com.barkwalk.membership.domain.MembershipPlan();
        setId(plan, 3L);
        setField(plan, "name", "Club");
        setField(plan, "priceCents", 4900);
        setField(plan, "currency", "EUR");
        setField(plan, "active", true);
        when(userRepository.findByIdForUpdate(9L)).thenReturn(Optional.of(new com.barkwalk.user.domain.User()));
        when(membershipPlanRepository.findById(3L)).thenReturn(Optional.of(plan));
        when(membershipRepository.findFirstByUserIdAndStatusOrderByCreatedAtDesc(9L, "ACTIVE"))
                .thenReturn(Optional.empty());
        com.barkwalk.membership.domain.Membership incomplete = new com.barkwalk.membership.domain.Membership();
        setId(incomplete, 11L);
        incomplete.setUserId(9L);
        incomplete.setPlanId(3L);
        incomplete.setStatus("INCOMPLETE");
        when(membershipRepository.findFirstByUserIdAndPlanIdAndStatusOrderByCreatedAtDesc(9L, 3L, "INCOMPLETE"))
                .thenReturn(Optional.of(incomplete));
        when(paymentRepository.findByMembershipId(11L)).thenReturn(Optional.empty());
        when(paymentSessionRepository.findByMembershipIdOrderByAttemptDesc(11L)).thenReturn(List.of());
        when(stripeGateway.createCheckoutSession(any()))
                .thenReturn(new CheckoutSessionCreated(
                        "cs_m", "https://checkout.stripe.test/cs_m", Instant.now().plusSeconds(1800)));
        when(paymentSessionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThat(checkoutService.startMembershipCheckout(3L).url()).isEqualTo("https://checkout.stripe.test/cs_m");
        ArgumentCaptor<CheckoutSessionCreate> captor = ArgumentCaptor.forClass(CheckoutSessionCreate.class);
        verify(stripeGateway).createCheckoutSession(captor.capture());
        assertThat(captor.getValue().amountCents()).isEqualTo(4900);
        assertThat(captor.getValue().mode()).isEqualTo("payment");
        assertThat(captor.getValue().idempotencyKey()).isEqualTo("membership-11-1");
        assertThat(captor.getValue().metadata()).containsEntry("membership_id", "11");
        verify(membershipRepository, never()).save(any());
    }

    @Test
    void startBookingCheckout_rejectsExpiredPaymentWindow() {
        Booking booking = pendingBooking(42L, 9L, 2000);
        booking.setPaymentExpiresAt(Instant.now().minusSeconds(5));
        when(bookingRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> checkoutService.startBookingCheckout(42L))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        verify(stripeGateway, never()).createCheckoutSession(any());
    }

    @Test
    void startBookingCheckout_rejectsAlreadyPaid() {
        Booking booking = pendingBooking(42L, 9L, 2000);
        when(bookingRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(booking));
        Payment payment = new Payment();
        payment.setStatus("SUCCEEDED");
        when(paymentRepository.findByBookingId(42L)).thenReturn(Optional.of(payment));

        assertThatThrownBy(() -> checkoutService.startBookingCheckout(42L))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
    }

    private static Booking pendingBooking(long id, long userId, int price) {
        Booking booking = new Booking();
        setId(booking, id);
        booking.setUserId(userId);
        booking.setWalkId(1L);
        booking.setStatus("PENDING_PAYMENT");
        booking.setPriceCents(price);
        booking.setPaymentRequired(true);
        booking.setPaymentExpiresAt(Instant.now().plus(40, ChronoUnit.MINUTES));
        return booking;
    }

    private static void setId(Object entity, long id) {
        setField(entity, "id", id);
    }

    private static void setField(Object entity, String name, Object value) {
        try {
            var f = entity.getClass().getDeclaredField(name);
            f.setAccessible(true);
            f.set(entity, value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
