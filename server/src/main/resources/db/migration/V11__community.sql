-- Anket türleri, bülten, belge paylaşımı, veli onayları, bildirim tercihleri, mesaj oluşturucu.

-- ---------- Modüller ----------
-- Bülten ve belge paylaşımı duyurusu açık olanlarda, veli onayları etkinliği açık olanlarda açık başlar.
INSERT INTO plan_features (plan_id, feature)
SELECT plan_id, f.feature FROM plan_features
JOIN (VALUES ('ANNOUNCEMENTS', 'BULLETIN'), ('ANNOUNCEMENTS', 'DOCUMENTS'), ('EVENTS', 'APPROVALS')) AS f (source, feature)
  ON plan_features.feature = f.source
ON CONFLICT DO NOTHING;
INSERT INTO organization_features (org_id, feature)
SELECT org_id, f.feature FROM organization_features
JOIN (VALUES ('ANNOUNCEMENTS', 'BULLETIN'), ('ANNOUNCEMENTS', 'DOCUMENTS'), ('EVENTS', 'APPROVALS')) AS f (source, feature)
  ON organization_features.feature = f.source
ON CONFLICT DO NOTHING;

-- ---------- Anket türleri ----------
ALTER TABLE polls ADD COLUMN kind TEXT;
UPDATE polls SET kind = CASE WHEN multiple_choice THEN 'MULTIPLE' ELSE 'SINGLE' END;
ALTER TABLE polls ALTER COLUMN kind SET NOT NULL;
ALTER TABLE polls ADD CONSTRAINT polls_kind_check CHECK (kind IN ('SINGLE', 'MULTIPLE', 'TEXT'));
ALTER TABLE polls DROP COLUMN multiple_choice;
ALTER TABLE polls ADD COLUMN allow_comment BOOLEAN NOT NULL DEFAULT FALSE;

-- Yazılı yanıt ya da yorum: kişi başına bir tane.
CREATE TABLE poll_comments (
    poll_id     UUID        NOT NULL REFERENCES polls (id) ON DELETE CASCADE,
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    body        TEXT        NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (poll_id, user_id)
);

-- ---------- Bülten ----------
CREATE TABLE bulletins (
    id            UUID PRIMARY KEY,
    org_id        UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    group_id      UUID        REFERENCES groups (id),
    title         TEXT        NOT NULL,
    period_label  TEXT,
    summary       TEXT,
    body          TEXT        NOT NULL,
    status        TEXT        NOT NULL CHECK (status IN ('DRAFT', 'PUBLISHED')),
    published_at  TIMESTAMPTZ,
    created_by    UUID        NOT NULL REFERENCES users (id),
    created_at    TIMESTAMPTZ NOT NULL,
    updated_at    TIMESTAMPTZ NOT NULL
);
CREATE INDEX bulletins_org_idx ON bulletins (org_id, created_at DESC);

-- ---------- Belge ----------
CREATE TABLE documents (
    id              UUID PRIMARY KEY,
    org_id          UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    group_id        UUID        REFERENCES groups (id),
    participant_id  UUID        REFERENCES participants (id) ON DELETE CASCADE,
    title           TEXT        NOT NULL,
    description     TEXT,
    file_name       TEXT        NOT NULL,
    content_type    TEXT        NOT NULL,
    size_bytes      BIGINT      NOT NULL CHECK (size_bytes > 0),
    storage_key     TEXT        NOT NULL UNIQUE,
    status          TEXT        NOT NULL CHECK (status IN ('PENDING', 'READY')),
    created_by      UUID        NOT NULL REFERENCES users (id),
    created_at      TIMESTAMPTZ NOT NULL,
    -- Tek çocuğa giden belgenin kitlesi o çocuktur; sınıf ayrıca yazılmaz.
    CHECK (participant_id IS NULL OR group_id IS NULL)
);
CREATE INDEX documents_org_idx ON documents (org_id, created_at DESC);
CREATE INDEX documents_participant_idx ON documents (participant_id);

-- ---------- Veli onayları ----------
CREATE TABLE approval_requests (
    id           UUID PRIMARY KEY,
    org_id       UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    group_id     UUID        REFERENCES groups (id),
    kind         TEXT        NOT NULL CHECK (kind IN ('TRIP', 'PHOTO', 'OTHER')),
    title        TEXT        NOT NULL,
    description  TEXT        NOT NULL,
    due_date     DATE,
    created_by   UUID        NOT NULL REFERENCES users (id),
    created_at   TIMESTAMPTZ NOT NULL
);
CREATE INDEX approval_requests_org_idx ON approval_requests (org_id, created_at DESC);

CREATE TABLE approval_responses (
    approval_id     UUID        NOT NULL REFERENCES approval_requests (id) ON DELETE CASCADE,
    participant_id  UUID        NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    decision        TEXT        NOT NULL CHECK (decision IN ('APPROVED', 'DECLINED')),
    note            TEXT,
    decided_by      UUID        REFERENCES users (id) ON DELETE SET NULL,
    decided_at      TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (approval_id, participant_id)
);

-- ---------- Bildirim tercihleri ----------
-- Yalnızca kapatılan kategoriler yazılır; satır yoksa anlık bildirim açıktır.
CREATE TABLE notification_preferences (
    user_id   UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    category  TEXT NOT NULL,
    push      BOOLEAN NOT NULL,
    PRIMARY KEY (user_id, category)
);

-- ---------- Mesaj oluşturucu ----------
ALTER TABLE message_templates ADD COLUMN category TEXT NOT NULL DEFAULT 'FEE' CHECK (category IN ('GENERAL', 'FEE'));
ALTER TABLE message_templates ALTER COLUMN category SET DEFAULT 'GENERAL';
ALTER TABLE message_templates ADD COLUMN created_by UUID REFERENCES users (id) ON DELETE SET NULL;

-- Gönderim kaydı: kim, ne zaman, kaç kişiye, kaç SMS (SMS ücretlidir; hesap sorulabilsin).
CREATE TABLE compose_log (
    id               UUID PRIMARY KEY,
    org_id           UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    sent_by          UUID        REFERENCES users (id) ON DELETE SET NULL,
    title            TEXT        NOT NULL,
    channels         TEXT        NOT NULL,
    recipient_count  INT         NOT NULL,
    sms_count        INT         NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL
);
CREATE INDEX compose_log_org_idx ON compose_log (org_id, created_at DESC);
