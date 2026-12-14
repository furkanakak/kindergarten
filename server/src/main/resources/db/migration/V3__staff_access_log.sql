-- Personel yetki değişiklik kaydı: hesap açma, rol değişikliği, izin verme / geri alma,
-- sistemden çıkarma ve geri açma. Hesaplar silinmez, pasife alınır (users.active = false).
-- Her değişiklik bir satırdır: kim (kurum personeli ya da platform ekibi), kimin, neyini, ne zaman.

CREATE TABLE staff_access_log (
    id                 UUID PRIMARY KEY,
    org_id             UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    user_id            UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    action             TEXT        NOT NULL CHECK (action IN
                           ('CREATED', 'ROLE_CHANGED', 'PERMISSION_GRANTED', 'PERMISSION_REVOKED', 'DEACTIVATED', 'REACTIVATED')),
    -- Rol için "Öğretmen → Yönetici", izin için iznin adı.
    detail             TEXT,
    -- İşlemi yapan: kurum içinden biri ya da platform ekibi (en fazla biri dolu; kişi silinirse ikisi de boş kalır).
    actor_user_id      UUID REFERENCES users (id) ON DELETE SET NULL,
    actor_platform_id  UUID REFERENCES platform_users (id) ON DELETE SET NULL,
    -- İşlem anındaki ad; kişi sonradan silinse ya da adı değişse de kayıt okunur kalır.
    actor_name         TEXT        NOT NULL,
    reason             TEXT,
    at                 TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (actor_user_id IS NULL OR actor_platform_id IS NULL)
);
CREATE INDEX staff_access_log_org_at_idx ON staff_access_log (org_id, at DESC);
CREATE INDEX staff_access_log_user_at_idx ON staff_access_log (user_id, at DESC);
