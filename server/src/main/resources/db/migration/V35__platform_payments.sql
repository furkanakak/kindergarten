-- Platform ücretlendirmesi: fatura kesilmez, ödeme entegrasyonu yoktur. Kurum tutarı havale / EFT ile gönderir,
-- platform ekibi ödeme dönemini elle "Ödendi" işaretler. Fatura takibi yerine dönem takibi.

-- Kurumun ücretlendirme dönemi ve dönemlerin hesaplandığı başlangıç günü (deneme bitişinin ertesi günü;
-- deneme yoksa açılış günü). Dönem değişince ödenmemiş gelecek dönemler yeni başlangıçtan yeniden kurulur.
ALTER TABLE organizations ADD COLUMN billing_period TEXT NOT NULL DEFAULT 'MONTHLY'
    CHECK (billing_period IN ('MONTHLY', 'YEARLY'));
ALTER TABLE organizations ADD COLUMN billing_starts_on DATE;
UPDATE organizations SET billing_starts_on = COALESCE(trial_ends_at + 1, (created_at AT TIME ZONE 'Europe/Istanbul')::date);
ALTER TABLE organizations ALTER COLUMN billing_starts_on SET NOT NULL;

-- Ödeme dönemleri. Kurum silinse de kayıt kurum adıyla kalır (platformun kendi gelir kaydı).
CREATE TABLE platform_payments (
    id             UUID PRIMARY KEY,
    org_id         UUID REFERENCES organizations (id) ON DELETE SET NULL,
    org_name       TEXT        NOT NULL,
    billing_period TEXT        NOT NULL CHECK (billing_period IN ('MONTHLY', 'YEARLY')),
    period_start   DATE        NOT NULL,
    period_end     DATE        NOT NULL,
    amount_kurus   BIGINT      NOT NULL CHECK (amount_kurus >= 0),
    paid_at        TIMESTAMPTZ,
    marked_by      UUID REFERENCES platform_users (id) ON DELETE SET NULL,
    note           TEXT,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (period_end >= period_start)
);
CREATE UNIQUE INDEX platform_payments_org_period_key ON platform_payments (org_id, period_start);
CREATE INDEX platform_payments_start_idx ON platform_payments (period_start DESC);

-- Eski fatura kayıtları kaybolmasın: her fatura, fatura tarihinden başlayan bir aylık döneme çevrilir.
INSERT INTO platform_payments (id, org_id, org_name, billing_period, period_start, period_end, amount_kurus, paid_at, note, created_at)
SELECT i.id, i.org_id, COALESCE(o.name, i.org_name, ''), 'MONTHLY', i.issued_on,
       (i.issued_on + INTERVAL '1 month' - INTERVAL '1 day')::date, i.amount_kurus, i.paid_at, i.note, i.created_at
FROM platform_invoices i LEFT JOIN organizations o ON o.id = i.org_id
ON CONFLICT DO NOTHING;

-- Taşınan dönemlerden sonrası üretilsin: başlangıç, taşınan son dönemin ertesi gününden önce olamaz.
UPDATE organizations o SET billing_starts_on = GREATEST(o.billing_starts_on, p.last_end + 1)
FROM (SELECT org_id, MAX(period_end) AS last_end FROM platform_payments WHERE org_id IS NOT NULL GROUP BY org_id) p
WHERE p.org_id = o.id;

DROP TABLE platform_invoices;
