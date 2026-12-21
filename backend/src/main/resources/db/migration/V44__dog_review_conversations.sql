-- Conversations admin ↔ maître pendant la validation d’un dossier chien.
ALTER TABLE conversations DROP CONSTRAINT IF EXISTS conversations_type_check;
ALTER TABLE conversations
    ADD CONSTRAINT conversations_type_check
    CHECK (conversation_type IN ('WALK', 'SUPPORT', 'DIRECT', 'MODERATION', 'DOG_REVIEW'));

ALTER TABLE conversations
    ADD COLUMN IF NOT EXISTS dog_id BIGINT REFERENCES dogs(id) ON DELETE SET NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uq_conversations_dog_review_open
    ON conversations (dog_id)
    WHERE conversation_type = 'DOG_REVIEW'
      AND archived_at IS NULL
      AND dog_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_conversations_dog_id
    ON conversations (dog_id)
    WHERE dog_id IS NOT NULL;
