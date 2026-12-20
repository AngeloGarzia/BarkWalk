-- Sessions Stripe Checkout (réservation ou adhésion). Tentatives et URL côté serveur uniquement.
CREATE TABLE payment_sessions (
    id                  BIGSERIAL PRIMARY KEY,
    booking_id          BIGINT REFERENCES bookings(id),
    membership_id       BIGINT REFERENCES memberships(id),
    stripe_session_id   VARCHAR(120) NOT NULL,
    checkout_url        TEXT NOT NULL,
    attempt             INTEGER NOT NULL,
    status              VARCHAR(30) NOT NULL,
    amount_cents        INTEGER NOT NULL,
    currency            VARCHAR(3) NOT NULL,
    expires_at          TIMESTAMPTZ NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT payment_sessions_target CHECK (
        (booking_id IS NOT NULL AND membership_id IS NULL)
        OR (booking_id IS NULL AND membership_id IS NOT NULL)
    ),
    CONSTRAINT payment_sessions_attempt_positive CHECK (attempt >= 1)
);

CREATE INDEX idx_payment_sessions_booking ON payment_sessions (booking_id, attempt);
CREATE INDEX idx_payment_sessions_membership ON payment_sessions (membership_id, attempt);
CREATE UNIQUE INDEX idx_payment_sessions_stripe ON payment_sessions (stripe_session_id);
