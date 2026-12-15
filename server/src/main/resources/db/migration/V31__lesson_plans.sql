-- Ders programı: sınıfın haftalık etkinlik planı. Hafta pazartesi başlar (kurumun saat diliminde hesaplanır).
-- Bir sınıfın bir haftası tek satırdır; satırları lesson_plan_entries tutar. Taslak veliye görünmez.

CREATE TABLE lesson_plan_weeks (
    id                    UUID        PRIMARY KEY,
    org_id                UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    group_id              UUID        NOT NULL REFERENCES groups (id) ON DELETE CASCADE,
    week_start            DATE        NOT NULL CHECK (EXTRACT(ISODOW FROM week_start) = 1),
    status                TEXT        NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'PUBLISHED')),
    published_at          TIMESTAMPTZ,
    -- Yayındaki haftada velilere bildirilmemiş değişiklik var mı.
    has_changes           BOOLEAN     NOT NULL DEFAULT FALSE,
    -- Son veli bildirimi (aynı hafta için saatte en çok bir bildirim).
    last_notified_at      TIMESTAMPTZ,
    created_by            UUID        REFERENCES users (id) ON DELETE SET NULL,
    created_at            TIMESTAMPTZ NOT NULL,
    updated_at            TIMESTAMPTZ NOT NULL,
    UNIQUE (group_id, week_start)
);

CREATE INDEX lesson_plan_weeks_org ON lesson_plan_weeks (org_id);

CREATE TABLE lesson_plan_entries (
    id           UUID        PRIMARY KEY,
    week_id      UUID        NOT NULL REFERENCES lesson_plan_weeks (id) ON DELETE CASCADE,
    day          DATE        NOT NULL CHECK (EXTRACT(ISODOW FROM day) BETWEEN 1 AND 5),
    start_time   TEXT        NOT NULL CHECK (start_time ~ '^([01][0-9]|2[0-3]):[0-5][0-9]$'),
    end_time     TEXT        CHECK (end_time IS NULL OR (end_time ~ '^([01][0-9]|2[0-3]):[0-5][0-9]$' AND end_time > start_time)),
    area         TEXT        NOT NULL CHECK (area IN ('LANGUAGE', 'ART', 'MUSIC', 'PLAY', 'SCIENCE', 'MATH', 'MOVEMENT', 'DRAMA', 'VALUES', 'OTHER')),
    title        TEXT        NOT NULL,
    description  TEXT,
    created_by   UUID        REFERENCES users (id) ON DELETE SET NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    updated_at   TIMESTAMPTZ NOT NULL
);

CREATE INDEX lesson_plan_entries_week_day ON lesson_plan_entries (week_id, day, start_time);

-- Modül: yemek listesi açık olan paketlerde ve kurumlarda açık başlar.
INSERT INTO plan_features (plan_id, feature)
SELECT plan_id, 'LESSON_PLAN' FROM plan_features WHERE feature = 'MENU'
ON CONFLICT DO NOTHING;
INSERT INTO organization_features (org_id, feature)
SELECT org_id, 'LESSON_PLAN' FROM organization_features WHERE feature = 'MENU'
ON CONFLICT DO NOTHING;
