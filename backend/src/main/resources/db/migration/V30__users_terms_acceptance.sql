-- Preuve d'acceptation des CGU à l'inscription (horodatage + version du texte).
ALTER TABLE users
    ADD COLUMN terms_accepted_at TIMESTAMPTZ,
    ADD COLUMN terms_version VARCHAR(20);
