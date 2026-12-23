-- Réserve documentaire de huit jours après une validation admin sans justificatifs complets.
ALTER TABLE dogs
    ADD COLUMN IF NOT EXISTS documents_due_at DATE;
