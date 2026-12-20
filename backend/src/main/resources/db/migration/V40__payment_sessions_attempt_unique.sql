-- Unicité des tentatives Checkout par réservation ou par adhésion.
CREATE UNIQUE INDEX idx_payment_sessions_booking_attempt
    ON payment_sessions (booking_id, attempt)
    WHERE booking_id IS NOT NULL;

CREATE UNIQUE INDEX idx_payment_sessions_membership_attempt
    ON payment_sessions (membership_id, attempt)
    WHERE membership_id IS NOT NULL;
