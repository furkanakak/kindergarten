-- Uzaktan metin yönetimi: diller ve sunucuda değiştirilen metinler.
-- Uygulamadaki metinlerin Türkçesi ve gömülü çevirileri koddadır (shared/i18n); burada yalnızca Platform
-- Yönetimi'nden yapılan değişiklikler durur. version, istemcinin "şu sürümden sonra ne değişti" diye
-- sormasını sağlar: her yayın dilin sürümünü artırır, değişen satırlar o sürümü alır.
CREATE TABLE languages (
    code TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    rtl BOOLEAN NOT NULL DEFAULT FALSE,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    version INTEGER NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE text_overrides (
    locale TEXT NOT NULL REFERENCES languages (code) ON DELETE CASCADE,
    key TEXT NOT NULL,
    -- NULL: değer kaldırıldı, gömülü metne dönüldü (istemciye "removed" olarak bildirilir).
    value TEXT,
    version INTEGER NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID REFERENCES platform_users (id) ON DELETE SET NULL,
    PRIMARY KEY (locale, key)
);

CREATE INDEX text_overrides_version ON text_overrides (locale, version);

INSERT INTO languages (code, name) VALUES ('tr', 'Türkçe'), ('en', 'English');
