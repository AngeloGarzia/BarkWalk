package com.barkwalk.payment.repository;

import com.barkwalk.payment.domain.PaymentSession;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentSessionRepository extends JpaRepository<PaymentSession, Long> {
    List<PaymentSession> findByBookingIdOrderByAttemptDesc(Long bookingId);

    List<PaymentSession> findByMembershipIdOrderByAttemptDesc(Long membershipId);

    Optional<PaymentSession> findByStripeSessionId(String stripeSessionId);
}
