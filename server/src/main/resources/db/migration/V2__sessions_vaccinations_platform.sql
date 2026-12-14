-- Oturum iptali, şifre linkleri, aşı takibi ve Platform Yönetimi.
-- Demo verisi yine burada DEĞİL; bu dosya canlıda da aynen çalışır.

-- ---------- Kurum kullanıcıları ----------

ALTER TABLE users ADD COLUMN last_login_at TIMESTAMPTZ;

-- ---------- Platform Yönetimi kullanıcıları (bizim ekip) ----------
-- Kurum kullanıcılarından ayrı tablo: platform hesabı hiçbir kuruma ait değildir ve kurum verisine
-- giden uç noktalar bu hesabı tanımaz.
CREATE TABLE platform_users (
    id             UUID PRIMARY KEY,
    email          TEXT        NOT NULL,
    display_name   TEXT        NOT NULL,
    role           TEXT        NOT NULL CHECK (role IN ('ADMIN', 'SUPPORT', 'FINANCE')),
    password_hash  TEXT        NOT NULL,
    active         BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_login_at  TIMESTAMPTZ
);
CREATE UNIQUE INDEX platform_users_email_uq ON platform_users (lower(email));

-- ---------- Oturumlar ----------
-- Her giriş bir satırdır; token yalnızca bu satırın kimliğini (sid) taşır. Çıkış, şifre değişikliği,
-- hesabın kapatılması ya da kurumun askıya alınması oturumu sunucuda hemen geçersiz kılar.
CREATE TABLE auth_sessions (
    id                UUID PRIMARY KEY,
    user_id           UUID REFERENCES users (id) ON DELETE CASCADE,
    platform_user_id  UUID REFERENCES platform_users (id) ON DELETE CASCADE,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at        TIMESTAMPTZ NOT NULL,
    revoked_at        TIMESTAMPTZ,
    user_agent        TEXT,
    CHECK ((user_id IS NULL) <> (platform_user_id IS NULL))
);
CREATE INDEX auth_sessions_user_idx ON auth_sessions (user_id) WHERE revoked_at IS NULL;

-- ---------- Şifre belirleme / sıfırlama linkleri ----------
-- Token'ın kendisi saklanmaz, SHA-256 özeti saklanır (veritabanı sızsa bile link kullanılamaz).
CREATE TABLE password_tokens (
    token_hash   TEXT PRIMARY KEY,
    user_id      UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    purpose      TEXT        NOT NULL CHECK (purpose IN ('SETUP', 'RESET')),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at   TIMESTAMPTZ NOT NULL,
    used_at      TIMESTAMPTZ,
    -- Kimin ürettiği: kurum yöneticisi ya da platform ekibi (biri dolu).
    created_by_user      UUID REFERENCES users (id) ON DELETE SET NULL,
    created_by_platform  UUID REFERENCES platform_users (id) ON DELETE SET NULL
);
CREATE INDEX password_tokens_user_idx ON password_tokens (user_id);

-- ---------- Aşı ----------
CREATE TABLE vaccinations (
    id               UUID PRIMARY KEY,
    participant_id   UUID        NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    vaccine          TEXT        NOT NULL,
    dose_label       TEXT,
    administered_on  DATE,
    due_on           DATE,
    note             TEXT,
    created_by       UUID        NOT NULL REFERENCES users (id),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (administered_on IS NOT NULL OR due_on IS NOT NULL)
);
CREATE INDEX vaccinations_participant_idx ON vaccinations (participant_id);

-- Aşı modülü, ilaç takibini açmış kurumlarda açık başlar.
INSERT INTO organization_features (org_id, feature)
SELECT org_id, 'VACCINATION' FROM organization_features WHERE feature = 'MEDICATION'
ON CONFLICT DO NOTHING;

-- ---------- Paketler ----------
CREATE TABLE plans (
    id                   UUID PRIMARY KEY,
    code                 TEXT        NOT NULL UNIQUE,
    name                 TEXT        NOT NULL,
    monthly_price_kurus  BIGINT      NOT NULL CHECK (monthly_price_kurus >= 0),
    max_participants     INT,
    active               BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Pakete dahil modüller. Kurum açılırken kurumun modülleri bunlarla başlar.
CREATE TABLE plan_features (
    plan_id  UUID NOT NULL REFERENCES plans (id) ON DELETE CASCADE,
    feature  TEXT NOT NULL,
    PRIMARY KEY (plan_id, feature)
);

-- ---------- Kurumun ticari durumu ----------
ALTER TABLE organizations
    ADD COLUMN status        TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('TRIAL', 'ACTIVE', 'SUSPENDED', 'CANCELLED')),
    ADD COLUMN plan_id       UUID REFERENCES plans (id),
    ADD COLUMN trial_ends_at DATE,
    ADD COLUMN paid_until    DATE;

-- Platform ekibinin kuruma özel modül kararı: paket varsayılanını açar (true) ya da kapatır (false).
-- Kurumun kullanabileceği modüller = paket modülleri + true olanlar - false olanlar.
-- Kurumun açtığı modüller (organization_features) her zaman bunun alt kümesi sayılır.
CREATE TABLE organization_feature_overrides (
    org_id   UUID    NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    feature  TEXT    NOT NULL,
    enabled  BOOLEAN NOT NULL,
    PRIMARY KEY (org_id, feature)
);

CREATE TABLE organization_notes (
    id          UUID PRIMARY KEY,
    org_id      UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    body        TEXT        NOT NULL,
    author_id   UUID        NOT NULL REFERENCES platform_users (id),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX organization_notes_org_idx ON organization_notes (org_id, created_at DESC);

-- ---------- Platform duyuruları (kurum yöneticilerine) ----------
CREATE TABLE platform_announcements (
    id            UUID PRIMARY KEY,
    title         TEXT        NOT NULL,
    body          TEXT        NOT NULL,
    org_id        UUID REFERENCES organizations (id) ON DELETE CASCADE,
    author_id     UUID        NOT NULL REFERENCES platform_users (id),
    published_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- ---------- Faturalar (takip; fatura kesmez) ----------
CREATE TABLE platform_invoices (
    id            UUID PRIMARY KEY,
    org_id        UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    number        TEXT        NOT NULL UNIQUE,
    period_label  TEXT        NOT NULL,
    amount_kurus  BIGINT      NOT NULL CHECK (amount_kurus >= 0),
    issued_on     DATE        NOT NULL,
    due_on        DATE        NOT NULL,
    paid_at       TIMESTAMPTZ,
    note          TEXT,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX platform_invoices_org_idx ON platform_invoices (org_id, issued_on DESC);

-- ---------- Değişiklik kaydı ----------
-- Platform ekibinin her değişikliği. Silinmez; özet kişisel veri içermez.
CREATE TABLE platform_audit_log (
    id          UUID PRIMARY KEY,
    actor_id    UUID        NOT NULL REFERENCES platform_users (id),
    action      TEXT        NOT NULL,
    org_id      UUID REFERENCES organizations (id) ON DELETE SET NULL,
    summary     TEXT        NOT NULL,
    at          TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX platform_audit_log_at_idx ON platform_audit_log (at DESC);
