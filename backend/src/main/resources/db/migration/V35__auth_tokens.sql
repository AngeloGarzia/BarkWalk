-- Jetons d'authentification à usage unique (empreinte SHA-256 uniquement).
CREATE TABLE auth_tokens (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type        VARCHAR(32) NOT NULL,
    token_hash  VARCHAR(64) NOT NULL UNIQUE,
    expires_at  TIMESTAMPTZ NOT NULL,
    used_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT auth_tokens_type_check CHECK (type IN ('EMAIL_VERIFY', 'PASSWORD_RESET', 'MAGIC_LOGIN'))
);

CREATE INDEX idx_auth_tokens_user_type ON auth_tokens (user_id, type);

CREATE OR REPLACE FUNCTION barkwalk_anonymize_user(p_user_id BIGINT)
RETURNS VOID
LANGUAGE plpgsql
AS $$
DECLARE
    v_public UUID;
BEGIN
    SELECT public_id INTO v_public FROM users WHERE id = p_user_id;
    IF v_public IS NULL THEN
        RAISE EXCEPTION 'user not found';
    END IF;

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
