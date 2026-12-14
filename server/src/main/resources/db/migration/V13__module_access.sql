-- Onaylanan sadeleştirilmiş yetki modeli: modül bazlı erişim, kişiye özel modül izni, iptal edilen kayıtlar,
-- işlem kaydı, geri alınabilir çocuk silme, anonim anket, personel-veli birebir konuşma.

-- Müdürün yalnız muhasebe / yalnız servis olan kişide tek tek açtığı modüller (StaffModule adları).
CREATE TABLE user_modules (
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    module      TEXT        NOT NULL,
    granted_by  UUID        REFERENCES users (id) ON DELETE SET NULL,
    granted_at  TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, module)
);

-- KVKK ölçülülük: öğretmen sağlık ve ilaç verisini yalnız kendi sınıfında görsün (varsayılan kapalı).
ALTER TABLE organizations ADD COLUMN teacher_health_own_class BOOLEAN NOT NULL DEFAULT false;

-- Aidat ödemesi ve ilaç talimatı silinmez, iptal edilir.
ALTER TABLE fee_payments ADD COLUMN cancelled_at TIMESTAMPTZ;
ALTER TABLE fee_payments ADD COLUMN cancelled_by UUID REFERENCES users (id) ON DELETE SET NULL;
ALTER TABLE fee_payments ADD COLUMN cancel_reason TEXT;
ALTER TABLE medications ADD COLUMN cancelled_at TIMESTAMPTZ;
ALTER TABLE medications ADD COLUMN cancelled_by UUID REFERENCES users (id) ON DELETE SET NULL;
ALTER TABLE medications ADD COLUMN cancel_reason TEXT;

-- Müdürün sildiği çocuk: 30 gün geri alınabilir, sonra bakım işi kalıcı siler.
ALTER TABLE participants ADD COLUMN deleted_at TIMESTAMPTZ;
ALTER TABLE participants ADD COLUMN deleted_by UUID REFERENCES users (id) ON DELETE SET NULL;
-- Silinmeden önce kayıt etkin miydi? Geri alınınca arşivlenmiş çocuk arşivde kalır.
ALTER TABLE participants ADD COLUMN active_before_delete BOOLEAN;
CREATE INDEX participants_deleted_idx ON participants (deleted_at) WHERE deleted_at IS NOT NULL;

ALTER TABLE polls ADD COLUMN anonymous BOOLEAN NOT NULL DEFAULT false;

-- Konuşma: staff_user_id boşsa sınıf konuşması (öğretmen ve müdür görür); doluysa o personelle veli arasında birebir
-- (muhasebe, servis). Sınıf konuşmasının bakım içeriği bu kişilere açılmaz.
ALTER TABLE threads ADD COLUMN staff_user_id UUID REFERENCES users (id) ON DELETE CASCADE;
ALTER TABLE threads DROP CONSTRAINT threads_participant_id_guardian_id_key;
CREATE UNIQUE INDEX threads_channel_key ON threads (participant_id, guardian_id, COALESCE(staff_user_id, '00000000-0000-0000-0000-000000000000'));

-- İşlem kaydı: yoklama, aidat, ilaç ve çocuk kaydı değişiklikleri (kim, ne, ne zaman). Kayıt silinmez; çocuk
-- kalıcı silinince onun satırları da gider (KVKK).
CREATE TABLE record_audit (
    id              UUID PRIMARY KEY,
    org_id          UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    entity          TEXT        NOT NULL,
    entity_id       UUID        NOT NULL,
    action          TEXT        NOT NULL,
    detail          TEXT,
    participant_id  UUID        REFERENCES participants (id) ON DELETE CASCADE,
    actor_id        UUID        REFERENCES users (id) ON DELETE SET NULL,
    actor_name      TEXT        NOT NULL,
    at              TIMESTAMPTZ NOT NULL
);
CREATE INDEX record_audit_org_idx ON record_audit (org_id, at DESC);
CREATE INDEX record_audit_participant_idx ON record_audit (participant_id);

-- Kişiye özel modül açma / kapatma da personel yetki kaydına yazılır.
ALTER TABLE staff_access_log DROP CONSTRAINT staff_access_log_action_check;
ALTER TABLE staff_access_log ADD CONSTRAINT staff_access_log_action_check CHECK (action IN
    ('CREATED', 'ROLE_CHANGED', 'PERMISSION_GRANTED', 'PERMISSION_REVOKED', 'MODULE_GRANTED', 'MODULE_REVOKED',
     'DEACTIVATED', 'REACTIVATED'));
