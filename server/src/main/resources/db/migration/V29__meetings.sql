-- Görüşme defteri: veli ile sınıf öğretmeni / müdür görüşmeleri.
-- Notlar, kararlar ve takip maddeleri yalnızca sınıf öğretmenleri ve müdür içindir; veliye yalnızca paylaşılan özet gider.

-- ---------- Modül ----------
-- Mesajlaşması açık paketlerde ve kurumlarda açık başlar (iletişim modülleriyle birlikte).
INSERT INTO plan_features (plan_id, feature)
SELECT plan_id, 'MEETINGS' FROM plan_features WHERE feature = 'MESSAGES'
ON CONFLICT DO NOTHING;
INSERT INTO organization_features (org_id, feature)
SELECT org_id, 'MEETINGS' FROM organization_features WHERE feature = 'MESSAGES'
ON CONFLICT DO NOTHING;

-- ---------- Görüşmeler ----------
CREATE TABLE meetings (
    id                 UUID PRIMARY KEY,
    org_id             UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    participant_id     UUID        NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    status             TEXT        NOT NULL CHECK (status IN ('REQUESTED', 'PROPOSED', 'SCHEDULED', 'HELD', 'REJECTED', 'CANCELLED')),
    topic              TEXT        NOT NULL,
    request_note       TEXT,
    -- Veli isteğiyse isteyen veli; personel planladıysa NULL (görüşme çocuğun bütün velilerine açıktır).
    requested_by       UUID        REFERENCES users (id) ON DELETE SET NULL,
    created_by         UUID        REFERENCES users (id) ON DELETE SET NULL,
    -- Görüşmeyi üstlenen personel: onaylayan, öneren ya da planlayan.
    handled_by         UUID        REFERENCES users (id) ON DELETE SET NULL,
    -- Kesinleşen saat; PROPOSED iken önerilen saat.
    starts_at          TIMESTAMPTZ,
    ends_at            TIMESTAMPTZ,
    location           TEXT,
    closed_reason      TEXT,
    closed_by          UUID        REFERENCES users (id) ON DELETE SET NULL,
    -- Kayıt (yalnız personel).
    held_at            TIMESTAMPTZ,
    attendees          TEXT,
    notes              TEXT,
    decisions          TEXT,
    recorded_by        UUID        REFERENCES users (id) ON DELETE SET NULL,
    recorded_at        TIMESTAMPTZ,
    -- Veliyle paylaşılan özet: veliye yalnızca summary_shared_at doluysa gider.
    summary            TEXT,
    summary_shared_at  TIMESTAMPTZ,
    created_at         TIMESTAMPTZ NOT NULL,
    updated_at         TIMESTAMPTZ NOT NULL,
    CHECK (ends_at IS NULL OR starts_at IS NULL OR ends_at > starts_at)
);
CREATE INDEX meetings_org_idx ON meetings (org_id, status);
CREATE INDEX meetings_participant_idx ON meetings (participant_id, created_at DESC);

-- Velinin uygun olduğu aralıklar.
CREATE TABLE meeting_slots (
    id          UUID PRIMARY KEY,
    meeting_id  UUID        NOT NULL REFERENCES meetings (id) ON DELETE CASCADE,
    position    INT         NOT NULL,
    starts_at   TIMESTAMPTZ NOT NULL,
    ends_at     TIMESTAMPTZ NOT NULL,
    CHECK (ends_at > starts_at)
);
CREATE INDEX meeting_slots_meeting_idx ON meeting_slots (meeting_id);

-- Takip maddeleri: yazıldığı görüşmeye bağlıdır; yapılana kadar çocuğun sonraki görüşmelerinde açık görünür.
CREATE TABLE meeting_follow_ups (
    id                   UUID PRIMARY KEY,
    meeting_id           UUID        NOT NULL REFERENCES meetings (id) ON DELETE CASCADE,
    participant_id       UUID        NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    position             INT         NOT NULL,
    text                 TEXT        NOT NULL,
    done_at              TIMESTAMPTZ,
    done_by              UUID        REFERENCES users (id) ON DELETE SET NULL,
    done_in_meeting_id   UUID        REFERENCES meetings (id) ON DELETE SET NULL,
    created_by           UUID        REFERENCES users (id) ON DELETE SET NULL,
    created_at           TIMESTAMPTZ NOT NULL
);
CREATE INDEX meeting_follow_ups_participant_idx ON meeting_follow_ups (participant_id, done_at);
CREATE INDEX meeting_follow_ups_meeting_idx ON meeting_follow_ups (meeting_id);
