-- Veliyi çocuktan ayırma. Etkin bağlantılar guardianships'ta kalır (bütün erişim denetimi oradan okur);
-- ayrılan bağlantı buraya taşınır: geçmiş korunur ve müdür yeniden bağlayabilir.
CREATE TABLE guardianships_ended (
    user_id        UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    participant_id UUID        NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    relation       TEXT        NOT NULL,
    ended_at       TIMESTAMPTZ NOT NULL,
    ended_by       UUID        REFERENCES users (id) ON DELETE SET NULL,
    reason         TEXT,
    PRIMARY KEY (user_id, participant_id)
);
