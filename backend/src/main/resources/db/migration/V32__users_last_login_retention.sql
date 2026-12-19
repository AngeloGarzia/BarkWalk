-- Dernière connexion et marqueur d'avertissement avant purge d'inactivité.
ALTER TABLE users
    ADD COLUMN last_login_at TIMESTAMPTZ,
    ADD COLUMN inactivity_warning_sent_at TIMESTAMPTZ;

UPDATE users
SET last_login_at = COALESCE(updated_at, created_at)
WHERE last_login_at IS NULL;
