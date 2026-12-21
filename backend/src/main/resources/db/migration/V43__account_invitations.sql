-- Invitations admin : création de compte par lien e-mail. Seul le hash du jeton est stocké.
CREATE TABLE account_invitations (
    id           BIGSERIAL PRIMARY KEY,
    email        VARCHAR(255) NOT NULL,
    first_name   VARCHAR(80),
    last_name    VARCHAR(80),
    token_hash   VARCHAR(64) NOT NULL UNIQUE,
    invited_by   BIGINT REFERENCES users(id) ON DELETE SET NULL,
    expires_at   TIMESTAMPTZ NOT NULL,
    accepted_at  TIMESTAMPTZ,
    revoked_at   TIMESTAMPTZ,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_account_invitations_email ON account_invitations (LOWER(email));
CREATE INDEX idx_account_invitations_pending
    ON account_invitations (expires_at)
    WHERE accepted_at IS NULL AND revoked_at IS NULL;

CREATE OR REPLACE FUNCTION barkwalk_anonymize_user(p_user_id BIGINT)
RETURNS VOID
LANGUAGE plpgsql
AS $$
DECLARE
    v_public UUID;
    v_email TEXT;
BEGIN
    SELECT public_id, email INTO v_public, v_email FROM users WHERE id = p_user_id;
    IF v_public IS NULL THEN
        RAISE EXCEPTION 'user not found';
    END IF;

    DELETE FROM account_invitations WHERE LOWER(email) = LOWER(v_email);

    DELETE FROM profile_photos WHERE user_id = p_user_id;

    DELETE FROM dog_photos
    WHERE dog_id IN (SELECT id FROM dogs WHERE owner_id = p_user_id);
    DELETE FROM dog_documents
    WHERE dog_id IN (SELECT id FROM dogs WHERE owner_id = p_user_id);
    DELETE FROM dogs WHERE owner_id = p_user_id;

    DELETE FROM walk_photos
    WHERE uploaded_by = p_user_id AND kind = 'GALLERY';
    DELETE FROM walk_photos
    WHERE kind = 'PROMO'
      AND walk_id IN (SELECT id FROM walks WHERE organizer_user_id = p_user_id);
    DELETE FROM walk_photos
    WHERE kind = 'PROMO'
      AND walk_id IN (
          SELECT w.id FROM walks w
          JOIN walker_profiles wp ON wp.id = w.walker_id
          WHERE wp.user_id = p_user_id
      );

    UPDATE walker_profiles
    SET siret = NULL,
        diploma_key = NULL,
        rc_pro_key = NULL,
        rc_pro_expires_at = NULL,
        stripe_connect_account = NULL,
        bio = NULL
    WHERE user_id = p_user_id;

    DELETE FROM walker_documents
    WHERE walker_id IN (SELECT id FROM walker_profiles WHERE user_id = p_user_id);

    DELETE FROM auth_tokens WHERE user_id = p_user_id;

    UPDATE users
    SET email = 'deleted+' || replace(v_public::text, '-', '') || '@anonymized.invalid',
        password_hash = NULL,
        enabled = FALSE,
        deleted = TRUE,
        deleted_at = NOW(),
        anonymized_at = NOW(),
        updated_at = NOW()
    WHERE id = p_user_id;

    UPDATE profiles
    SET first_name = 'Membre',
        last_name = 'supprimé',
        pseudo = NULL,
        phone = NULL,
        bio = NULL,
        photo_key = NULL,
        updated_at = NOW()
    WHERE user_id = p_user_id;

    UPDATE refresh_tokens SET revoked = TRUE WHERE user_id = p_user_id AND revoked IS FALSE;
END;
$$;
