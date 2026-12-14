-- Çocuk odaklı modüller: sağlık kartı, teslim alacak kişiler, uyku takibi, ön kayıt.

-- ---------- Modüller ----------
-- Yeni modüller, akraba oldukları modülü açmış paket ve kurumlarda açık başlar:
-- sağlık kartı ilaç takibiyle, uyku günlük raporla, ön kayıt aidat takibiyle (yönetim paketi).
INSERT INTO plan_features (plan_id, feature)
SELECT plan_id, m.new_feature FROM plan_features
JOIN (VALUES ('MEDICATION', 'HEALTH_CARD'), ('DAILY_REPORT', 'SLEEP'), ('FEES', 'PRE_REGISTRATION')) AS m (existing, new_feature)
  ON plan_features.feature = m.existing
ON CONFLICT DO NOTHING;

INSERT INTO organization_features (org_id, feature)
SELECT org_id, m.new_feature FROM organization_features
JOIN (VALUES ('MEDICATION', 'HEALTH_CARD'), ('DAILY_REPORT', 'SLEEP'), ('FEES', 'PRE_REGISTRATION')) AS m (existing, new_feature)
  ON organization_features.feature = m.existing
ON CONFLICT DO NOTHING;

-- ---------- Sağlık kartı ----------
CREATE TABLE health_cards (
    participant_id  UUID PRIMARY KEY REFERENCES participants (id) ON DELETE CASCADE,
    blood_type      TEXT,
    doctor_name     TEXT,
    doctor_phone    TEXT,
    updated_by      UUID        REFERENCES users (id) ON DELETE SET NULL,
    updated_at      TIMESTAMPTZ NOT NULL
);

CREATE TABLE health_allergies (
    id              UUID PRIMARY KEY,
    participant_id  UUID NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    position        INT  NOT NULL,
    name            TEXT NOT NULL,
    severity        TEXT NOT NULL CHECK (severity IN ('MILD', 'MODERATE', 'SEVERE')),
    reaction        TEXT
);
CREATE INDEX health_allergies_participant_idx ON health_allergies (participant_id);

CREATE TABLE health_conditions (
    id              UUID PRIMARY KEY,
    participant_id  UUID NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    position        INT  NOT NULL,
    name            TEXT NOT NULL,
    note            TEXT
);
CREATE INDEX health_conditions_participant_idx ON health_conditions (participant_id);

CREATE TABLE emergency_contacts (
    id              UUID PRIMARY KEY,
    participant_id  UUID NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    position        INT  NOT NULL,
    name            TEXT NOT NULL,
    relation        TEXT NOT NULL,
    phone           TEXT NOT NULL
);
CREATE INDEX emergency_contacts_participant_idx ON emergency_contacts (participant_id);

-- Çocuk kaydındaki serbest metin alerji alanı karta taşınır (virgülle ayrılmış her parça bir alerji olur);
-- alan kaldırılır, çocuk kaydındaki "alerjiler" artık karttan türetilir (tek doğru kaynak).
INSERT INTO health_allergies (id, participant_id, position, name, severity)
SELECT gen_random_uuid(), p.id, (a.ordinality - 1)::int, btrim(a.part), 'MODERATE'
FROM participants p
CROSS JOIN LATERAL unnest(string_to_array(p.allergies, ',')) WITH ORDINALITY AS a (part, ordinality)
WHERE p.allergies IS NOT NULL AND btrim(a.part) <> '';

INSERT INTO health_cards (participant_id, updated_at)
SELECT DISTINCT participant_id, now() FROM health_allergies;

ALTER TABLE participants DROP COLUMN allergies;

-- ---------- Teslim alacak kişiler ----------
CREATE TABLE pickup_people (
    id              UUID PRIMARY KEY,
    participant_id  UUID        NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    name            TEXT        NOT NULL,
    relation        TEXT        NOT NULL,
    phone           TEXT,
    note            TEXT,
    active          BOOLEAN     NOT NULL DEFAULT TRUE,
    created_by      UUID        NOT NULL REFERENCES users (id),
    created_at      TIMESTAMPTZ NOT NULL
);
CREATE INDEX pickup_people_participant_idx ON pickup_people (participant_id);

-- Teslimde kimin teslim aldığı: veli (guardian_user_id) ya da yetkili kişi (pickup_person_id).
-- İkisi de boşsa ve tür PICKED_UP ise kayıt doğrulanmamıştır.
ALTER TABLE handovers
    ADD COLUMN guardian_user_id  UUID REFERENCES users (id) ON DELETE SET NULL,
    ADD COLUMN pickup_person_id  UUID REFERENCES pickup_people (id) ON DELETE SET NULL,
    ADD COLUMN verified          BOOLEAN;

-- ---------- Uyku ----------
CREATE TABLE sleep_records (
    id              UUID PRIMARY KEY,
    participant_id  UUID        NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    day             DATE        NOT NULL,
    started_at      TIMESTAMPTZ NOT NULL,
    ended_at        TIMESTAMPTZ,
    note            TEXT,
    recorded_by     UUID        NOT NULL REFERENCES users (id),
    updated_at      TIMESTAMPTZ NOT NULL,
    CHECK (ended_at IS NULL OR ended_at >= started_at)
);
CREATE INDEX sleep_records_participant_day_idx ON sleep_records (participant_id, day);
-- Bir çocuğun aynı anda yalnızca bir açık uyku kaydı olur.
CREATE UNIQUE INDEX sleep_records_open_idx ON sleep_records (participant_id) WHERE ended_at IS NULL;

-- ---------- Ön kayıt ----------
CREATE TABLE pre_registrations (
    id                   UUID PRIMARY KEY,
    org_id               UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    status               TEXT        NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    child_first_name     TEXT        NOT NULL,
    child_last_name      TEXT        NOT NULL,
    child_birth_date     DATE        NOT NULL,
    desired_group_id     UUID        REFERENCES groups (id) ON DELETE SET NULL,
    desired_start_date   DATE,
    guardian_name        TEXT        NOT NULL,
    guardian_relation    TEXT        NOT NULL,
    guardian_phone       TEXT        NOT NULL,
    guardian_email       TEXT,
    note                 TEXT,
    privacy_accepted_at  TIMESTAMPTZ NOT NULL,
    created_at           TIMESTAMPTZ NOT NULL,
    decided_by           UUID        REFERENCES users (id) ON DELETE SET NULL,
    decided_at           TIMESTAMPTZ,
    decision_note        TEXT,
    participant_id       UUID        REFERENCES participants (id) ON DELETE SET NULL,
    invite_code          TEXT
);
CREATE INDEX pre_registrations_org_idx ON pre_registrations (org_id, status, created_at DESC);
