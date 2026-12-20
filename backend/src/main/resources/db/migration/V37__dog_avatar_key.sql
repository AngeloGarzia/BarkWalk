-- Avatar sticker prédéfini (01–20), distinct des photos du chien.
ALTER TABLE dogs
    ADD COLUMN IF NOT EXISTS avatar_key VARCHAR(8);

UPDATE dogs
SET avatar_key = LPAD(((((id - 1) % 20) + 1))::text, 2, '0')
WHERE avatar_key IS NULL;

ALTER TABLE dogs
    ALTER COLUMN avatar_key SET DEFAULT '01';

ALTER TABLE dogs
    ALTER COLUMN avatar_key SET NOT NULL;

ALTER TABLE dogs DROP CONSTRAINT IF EXISTS dogs_avatar_key_check;
ALTER TABLE dogs
    ADD CONSTRAINT dogs_avatar_key_check
    CHECK (avatar_key ~ '^(0[1-9]|1[0-9]|20)$');
