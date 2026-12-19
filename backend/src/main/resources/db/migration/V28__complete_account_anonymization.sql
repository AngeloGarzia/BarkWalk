-- Anonymisation RGPD complète : chiens, documents, justificatifs encadrant.
-- Les réservations, messages, avis, paiements et l'audit restent en place.

ALTER TABLE bookings ALTER COLUMN dog_id DROP NOT NULL;
ALTER TABLE bookings DROP CONSTRAINT IF EXISTS bookings_dog_id_fkey;
ALTER TABLE bookings
    ADD CONSTRAINT bookings_dog_id_fkey
    FOREIGN KEY (dog_id) REFERENCES dogs(id) ON DELETE SET NULL ON UPDATE CASCADE;

ALTER TABLE waitlist_entries ALTER COLUMN dog_id DROP NOT NULL;
ALTER TABLE waitlist_entries DROP CONSTRAINT IF EXISTS waitlist_entries_dog_id_fkey;
ALTER TABLE waitlist_entries
    ADD CONSTRAINT waitlist_entries_dog_id_fkey
    FOREIGN KEY (dog_id) REFERENCES dogs(id) ON DELETE SET NULL ON UPDATE CASCADE;

ALTER TABLE walk_report_dog_notes ALTER COLUMN dog_id DROP NOT NULL;
ALTER TABLE walk_report_dog_notes DROP CONSTRAINT IF EXISTS walk_report_dog_notes_dog_id_fkey;
ALTER TABLE walk_report_dog_notes
    ADD CONSTRAINT walk_report_dog_notes_dog_id_fkey
    FOREIGN KEY (dog_id) REFERENCES dogs(id) ON DELETE SET NULL ON UPDATE CASCADE;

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

    UPDATE walker_profiles
    SET siret = NULL,
        diploma_key = NULL,
        rc_pro_key = NULL,
        rc_pro_expires_at = NULL,
        stripe_connect_account = NULL
    WHERE user_id = p_user_id;

    DELETE FROM walker_documents
    WHERE walker_id IN (SELECT id FROM walker_profiles WHERE user_id = p_user_id);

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
