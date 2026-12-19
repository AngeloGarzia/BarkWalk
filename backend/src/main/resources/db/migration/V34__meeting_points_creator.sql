-- Créateur et horodatage des points de rendez-vous (plafond quotidien, doublons).
ALTER TABLE meeting_points
    ADD COLUMN IF NOT EXISTS created_by BIGINT REFERENCES users(id),
    ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

CREATE INDEX IF NOT EXISTS idx_meeting_points_created_by_created_at
    ON meeting_points (created_by, created_at);

CREATE UNIQUE INDEX IF NOT EXISTS uq_meeting_points_city_normalized_name
    ON meeting_points (city_id, lower(btrim(name)))
    WHERE active IS TRUE;
