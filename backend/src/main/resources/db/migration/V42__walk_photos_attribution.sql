-- Attribution Wikimedia : auteur, licence et page source.
ALTER TABLE walk_photos
    ADD COLUMN IF NOT EXISTS source_url TEXT,
    ADD COLUMN IF NOT EXISTS author VARCHAR(240),
    ADD COLUMN IF NOT EXISTS license_short_name VARCHAR(80),
    ADD COLUMN IF NOT EXISTS license_url TEXT;
