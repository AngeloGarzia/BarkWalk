-- Consentement de diffusion des photos de balade, et masquage après signalement.
ALTER TABLE walk_photos
    ADD COLUMN consent_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN hidden BOOLEAN NOT NULL DEFAULT FALSE;
