-- Velinin "bugün çocuğu kim alacak?" seçimi: çocuk + gün başına tek kayıt, yeniden seçilince üzerine yazılır.
-- Öğretmen teslim ederken görür. OTHER için ad ve yakınlık isteğe bağlıdır.
CREATE TABLE pickup_plans (
    participant_id  UUID        NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    day             DATE        NOT NULL,
    who             TEXT        NOT NULL CHECK (who IN ('MOTHER', 'FATHER', 'OTHER')),
    person_name     TEXT,
    relation        TEXT,
    set_by          UUID        NOT NULL REFERENCES users (id),
    set_at          TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (participant_id, day)
);
