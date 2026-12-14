-- Kurum yaşam döngüsü: deneme bitişi, kapatma, 30 günlük bekleme, kalıcı silme ve KVKK silme kaydı.

ALTER TABLE organizations
    ADD COLUMN closed_at       TIMESTAMPTZ,
    ADD COLUMN closed_reason   TEXT,
    ADD COLUMN deletion_due_at TIMESTAMPTZ;
CREATE INDEX organizations_deletion_due_idx ON organizations (deletion_due_at) WHERE deletion_due_at IS NOT NULL;

-- Otomatik işlemleri (deneme bitişi, zamanlı silme) bir kişi değil sistem yapar: actor_id boş kalır.
-- Kurum silinince kayıt kaybolmasın diye kurumun adı da kayda yazılır.
ALTER TABLE platform_audit_log ALTER COLUMN actor_id DROP NOT NULL;
ALTER TABLE platform_audit_log ADD COLUMN org_name TEXT;
UPDATE platform_audit_log a SET org_name = o.name FROM organizations o WHERE o.id = a.org_id;

-- Faturalar yasal saklama süresince kalır: kurum silinse de fatura ve üzerindeki kurum adı durur.
ALTER TABLE platform_invoices ADD COLUMN org_name TEXT;
UPDATE platform_invoices i SET org_name = o.name FROM organizations o WHERE o.id = i.org_id;
ALTER TABLE platform_invoices ALTER COLUMN org_id DROP NOT NULL;
ALTER TABLE platform_invoices DROP CONSTRAINT platform_invoices_org_id_fkey;
ALTER TABLE platform_invoices ADD CONSTRAINT platform_invoices_org_id_fkey
    FOREIGN KEY (org_id) REFERENCES organizations (id) ON DELETE SET NULL;

-- Gönderilmiş uyarılar: aynı uyarı (ör. aynı deneme bitişi için) iki kez gitmesin.
CREATE TABLE organization_notices (
    org_id  UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    kind    TEXT        NOT NULL,
    ref     TEXT        NOT NULL,
    sent_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (org_id, kind, ref)
);

-- KVKK silme kaydı. Kurum satırına bağlı değildir: kurum silindikten sonra da kalır.
-- Kişisel veri içermez (kurum adı, kim, ne zaman, kaç kayıt).
CREATE TABLE organization_deletions (
    id             UUID PRIMARY KEY,
    org_id         UUID        NOT NULL,
    org_name       TEXT        NOT NULL,
    mode           TEXT        NOT NULL,
    closed_at      TIMESTAMPTZ,
    closed_reason  TEXT,
    deleted_by     UUID REFERENCES platform_users (id) ON DELETE SET NULL,
    deleted_by_name TEXT       NOT NULL,
    deleted_at     TIMESTAMPTZ NOT NULL,
    summary        TEXT        NOT NULL
);
CREATE INDEX organization_deletions_at_idx ON organization_deletions (deleted_at DESC);
-- Bir kurum bir kez silinir: kaydı ilk yazan sunucu silmeyi üstlenir (birden çok sunucu aynı anda çalışabilir).
CREATE UNIQUE INDEX organization_deletions_org_idx ON organization_deletions (org_id);
