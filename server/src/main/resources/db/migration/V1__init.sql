-- İlk şema. Tablo adları kreşe kilitlenmez: kurum (organizations) → grup (groups) → katılımcı (participants).
-- Bu dosya canlıda da aynen çalışır; demo verisi burada DEĞİL, yalnızca yerel profilde DemoSeeder ile yüklenir.

CREATE TABLE organizations (
    id          UUID PRIMARY KEY,
    name        TEXT        NOT NULL,
    kind        TEXT        NOT NULL DEFAULT 'kindergarten',
    timezone    TEXT        NOT NULL DEFAULT 'Europe/Istanbul',
    city        TEXT,
    -- Marka: ortak uygulamada tema rengi ve logo; kuruma özel derlemede uygulama kimliği.
    brand_color TEXT        NOT NULL DEFAULT '#2F7D6D',
    logo_key    TEXT,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Kurumda açık modüller (yoklama, aidat ...). Satır yoksa modül kapalıdır.
CREATE TABLE organization_features (
    org_id   UUID NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    feature  TEXT NOT NULL,
    PRIMARY KEY (org_id, feature)
);

CREATE TABLE groups (
    id          UUID PRIMARY KEY,
    org_id      UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    name        TEXT        NOT NULL,
    age_range   TEXT,
    color       TEXT,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX groups_org_idx ON groups (org_id);

CREATE TABLE users (
    id               UUID PRIMARY KEY,
    org_id           UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    role             TEXT        NOT NULL CHECK (role IN ('ADMIN', 'TEACHER', 'STAFF', 'DRIVER', 'GUARDIAN')),
    display_name     TEXT        NOT NULL,
    email            TEXT,
    phone            TEXT,
    password_hash    TEXT,
    active           BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX users_email_uq ON users (lower(email)) WHERE email IS NOT NULL;
CREATE INDEX users_org_idx ON users (org_id);

-- Personele verilen izinler (FEES, ENROLLMENT ...). Yönetici tüm izinlere sahiptir, burada tutulmaz.
CREATE TABLE user_permissions (
    user_id     UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    permission  TEXT NOT NULL,
    PRIMARY KEY (user_id, permission)
);

-- Öğretmen / servis görevlisinin sorumlu olduğu gruplar
CREATE TABLE staff_groups (
    user_id   UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    group_id  UUID NOT NULL REFERENCES groups (id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, group_id)
);

CREATE TABLE participants (
    id          UUID PRIMARY KEY,
    org_id      UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    group_id    UUID        NOT NULL REFERENCES groups (id),
    first_name  TEXT        NOT NULL,
    last_name   TEXT        NOT NULL,
    birth_date  DATE,
    allergies   TEXT,
    notes       TEXT,
    photo_key   TEXT,
    active      BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX participants_group_idx ON participants (group_id);

-- Veli ↔ çocuk: bir çocuğun birden çok velisi, bir velinin birden çok çocuğu olabilir
CREATE TABLE guardianships (
    user_id         UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    participant_id  UUID NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    relation        TEXT NOT NULL,
    PRIMARY KEY (user_id, participant_id)
);
CREATE INDEX guardianships_participant_idx ON guardianships (participant_id);

CREATE TABLE invites (
    code            TEXT PRIMARY KEY,
    org_id          UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    participant_id  UUID        NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    relation        TEXT        NOT NULL,
    created_by      UUID        NOT NULL REFERENCES users (id),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at      TIMESTAMPTZ NOT NULL,
    used_at         TIMESTAMPTZ,
    used_by         UUID REFERENCES users (id)
);

CREATE TABLE attendance (
    participant_id  UUID        NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    day             DATE        NOT NULL,
    status          TEXT        NOT NULL CHECK (status IN ('PRESENT', 'ABSENT', 'REPORTED_ABSENT', 'UNKNOWN')),
    check_in_at     TIMESTAMPTZ,
    note            TEXT,
    guardian_note   TEXT,
    recorded_by     UUID REFERENCES users (id),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (participant_id, day)
);

CREATE TABLE daily_reports (
    participant_id  UUID        NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    day             DATE        NOT NULL,
    breakfast       TEXT,
    lunch           TEXT,
    snack           TEXT,
    nap_minutes     INT,
    mood            TEXT,
    note            TEXT,
    updated_by      UUID REFERENCES users (id),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (participant_id, day)
);

CREATE TABLE medications (
    id              UUID PRIMARY KEY,
    participant_id  UUID        NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    name            TEXT        NOT NULL,
    dosage          TEXT        NOT NULL,
    instructions    TEXT,
    time_of_day     TEXT        NOT NULL,
    start_date      DATE        NOT NULL,
    end_date        DATE        NOT NULL,
    created_by      UUID        NOT NULL REFERENCES users (id),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX medications_participant_idx ON medications (participant_id);

CREATE TABLE medication_doses (
    medication_id  UUID        NOT NULL REFERENCES medications (id) ON DELETE CASCADE,
    day            DATE        NOT NULL,
    given_at       TIMESTAMPTZ NOT NULL,
    given_by       UUID        NOT NULL REFERENCES users (id),
    note           TEXT,
    PRIMARY KEY (medication_id, day)
);

CREATE TABLE media (
    id            UUID PRIMARY KEY,
    org_id        UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    group_id      UUID        NOT NULL REFERENCES groups (id),
    kind          TEXT        NOT NULL CHECK (kind IN ('PHOTO', 'VIDEO')),
    storage_key   TEXT        NOT NULL UNIQUE,
    content_type  TEXT        NOT NULL,
    size_bytes    BIGINT      NOT NULL,
    caption       TEXT,
    status        TEXT        NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'READY')),
    uploaded_by   UUID        NOT NULL REFERENCES users (id),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX media_group_created_idx ON media (group_id, created_at DESC);

CREATE TABLE media_tags (
    media_id        UUID NOT NULL REFERENCES media (id) ON DELETE CASCADE,
    participant_id  UUID NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    PRIMARY KEY (media_id, participant_id)
);
CREATE INDEX media_tags_participant_idx ON media_tags (participant_id);

CREATE TABLE announcements (
    id          UUID PRIMARY KEY,
    org_id      UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    group_id    UUID REFERENCES groups (id),
    title       TEXT        NOT NULL,
    body        TEXT        NOT NULL,
    created_by  UUID        NOT NULL REFERENCES users (id),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE events (
    id                UUID PRIMARY KEY,
    org_id            UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    group_id          UUID REFERENCES groups (id),
    title             TEXT        NOT NULL,
    description       TEXT        NOT NULL,
    starts_at         TIMESTAMPTZ NOT NULL,
    ends_at           TIMESTAMPTZ,
    location          TEXT,
    requires_consent  BOOLEAN     NOT NULL DEFAULT FALSE,
    created_by        UUID        NOT NULL REFERENCES users (id),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE event_consents (
    event_id        UUID        NOT NULL REFERENCES events (id) ON DELETE CASCADE,
    participant_id  UUID        NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    decision        TEXT        NOT NULL CHECK (decision IN ('APPROVED', 'DECLINED')),
    decided_by      UUID        NOT NULL REFERENCES users (id),
    decided_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (event_id, participant_id)
);

CREATE TABLE menu_days (
    org_id     UUID NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    day        DATE NOT NULL,
    breakfast  TEXT NOT NULL,
    lunch      TEXT NOT NULL,
    snack      TEXT NOT NULL,
    PRIMARY KEY (org_id, day)
);

CREATE TABLE handovers (
    id              UUID PRIMARY KEY,
    participant_id  UUID        NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    day             DATE        NOT NULL,
    type            TEXT        NOT NULL CHECK (type IN ('ARRIVED', 'PICKED_UP')),
    at              TIMESTAMPTZ NOT NULL,
    person_name     TEXT,
    relation        TEXT,
    note            TEXT,
    recorded_by     UUID        NOT NULL REFERENCES users (id)
);
CREATE INDEX handovers_participant_day_idx ON handovers (participant_id, day);

CREATE TABLE polls (
    id               UUID PRIMARY KEY,
    org_id           UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    group_id         UUID REFERENCES groups (id),
    question         TEXT        NOT NULL,
    multiple_choice  BOOLEAN     NOT NULL DEFAULT FALSE,
    closes_at        TIMESTAMPTZ,
    created_by       UUID        NOT NULL REFERENCES users (id),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE poll_options (
    id        UUID PRIMARY KEY,
    poll_id   UUID NOT NULL REFERENCES polls (id) ON DELETE CASCADE,
    text      TEXT NOT NULL,
    position  INT  NOT NULL
);

CREATE TABLE poll_votes (
    poll_id    UUID        NOT NULL REFERENCES polls (id) ON DELETE CASCADE,
    option_id  UUID        NOT NULL REFERENCES poll_options (id) ON DELETE CASCADE,
    user_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    voted_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (option_id, user_id)
);

-- Konuşma = (çocuk, veli). Çocuğun grubundaki öğretmenler ve yönetici konuşmayı görür.
CREATE TABLE threads (
    id              UUID PRIMARY KEY,
    org_id          UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    participant_id  UUID        NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    guardian_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (participant_id, guardian_id)
);

CREATE TABLE messages (
    id          UUID PRIMARY KEY,
    thread_id   UUID        NOT NULL REFERENCES threads (id) ON DELETE CASCADE,
    sender_id   UUID        NOT NULL REFERENCES users (id),
    body        TEXT        NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX messages_thread_created_idx ON messages (thread_id, created_at);

CREATE TABLE thread_reads (
    thread_id     UUID        NOT NULL REFERENCES threads (id) ON DELETE CASCADE,
    user_id       UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    last_read_at  TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (thread_id, user_id)
);

CREATE TABLE fee_periods (
    id            UUID PRIMARY KEY,
    org_id        UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    name          TEXT        NOT NULL,
    amount_kurus  BIGINT      NOT NULL CHECK (amount_kurus >= 0),
    due_date      DATE        NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE fee_charges (
    id                UUID PRIMARY KEY,
    period_id         UUID        NOT NULL REFERENCES fee_periods (id) ON DELETE CASCADE,
    participant_id    UUID        NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    amount_kurus      BIGINT      NOT NULL,
    paid_at           TIMESTAMPTZ,
    payment_note      TEXT,
    recorded_by       UUID REFERENCES users (id),
    last_reminder_at  TIMESTAMPTZ,
    UNIQUE (period_id, participant_id)
);

CREATE TABLE message_templates (
    id      UUID PRIMARY KEY,
    org_id  UUID NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    title   TEXT NOT NULL,
    body    TEXT NOT NULL
);

CREATE TABLE notifications (
    id          UUID PRIMARY KEY,
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    type        TEXT        NOT NULL,
    title       TEXT        NOT NULL,
    body        TEXT        NOT NULL,
    data        TEXT        NOT NULL DEFAULT '{}',
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    read_at     TIMESTAMPTZ
);
CREATE INDEX notifications_user_created_idx ON notifications (user_id, created_at DESC);

CREATE TABLE device_tokens (
    token       TEXT PRIMARY KEY,
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    platform    TEXT        NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- KVKK: aydınlatma metni ve açık rıza metinleri, sürümlü. Metin değişince yeni sürüm yayınlanır,
-- eski kararlar saklanır (ispat yükü kurumdadır) ve kullanıcıdan yeniden karar istenir.
CREATE TABLE legal_documents (
    id            UUID PRIMARY KEY,
    org_id        UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    kind          TEXT        NOT NULL CHECK (kind IN ('PRIVACY_NOTICE', 'EXPLICIT_CONSENT')),
    purpose       TEXT        NOT NULL,
    version       INT         NOT NULL,
    title         TEXT        NOT NULL,
    body          TEXT        NOT NULL,
    published_by  UUID REFERENCES users (id),
    published_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (org_id, kind, purpose, version)
);

-- Her karar ayrı satırdır (silinmez): kim, hangi sürüme, ne zaman, onay mı ret mi.
CREATE TABLE consent_decisions (
    id           UUID PRIMARY KEY,
    document_id  UUID        NOT NULL REFERENCES legal_documents (id) ON DELETE CASCADE,
    user_id      UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    accepted     BOOLEAN     NOT NULL,
    decided_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    user_agent   TEXT
);
CREATE INDEX consent_decisions_user_idx ON consent_decisions (user_id, document_id, decided_at DESC);
