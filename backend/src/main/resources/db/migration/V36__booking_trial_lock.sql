-- L'index unique d'essai existe déjà (V3). On le recrée de façon idempotente
-- pour documenter la contrainte sous concurrence, en plus du verrou utilisateur.
CREATE UNIQUE INDEX IF NOT EXISTS uq_bookings_one_trial_per_user
    ON bookings (user_id)
    WHERE is_trial IS TRUE;
