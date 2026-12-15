-- Personel ↔ personel birebir konuşma: çocuk ve veli yoktur, iki personel vardır. Çift tek konuşmadır:
-- küçük kimlik staff_user_id'de, büyük kimlik peer_user_id'de durur (aynı çift için ikinci kayıt açılmaz).
ALTER TABLE threads ALTER COLUMN participant_id DROP NOT NULL;
ALTER TABLE threads ALTER COLUMN guardian_id DROP NOT NULL;
ALTER TABLE threads ADD COLUMN peer_user_id UUID REFERENCES users (id) ON DELETE CASCADE;
ALTER TABLE threads ADD CONSTRAINT threads_kind_check CHECK (
    (peer_user_id IS NULL AND participant_id IS NOT NULL AND guardian_id IS NOT NULL)
    OR (peer_user_id IS NOT NULL AND participant_id IS NULL AND guardian_id IS NULL
        AND staff_user_id IS NOT NULL AND staff_user_id < peer_user_id)
);
CREATE UNIQUE INDEX threads_staff_pair_key ON threads (staff_user_id, peer_user_id) WHERE peer_user_id IS NOT NULL;
CREATE INDEX threads_peer_idx ON threads (peer_user_id) WHERE peer_user_id IS NOT NULL;
