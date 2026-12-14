-- Aidat takibinin genişletilmesi (aylık plan, ödeme kayıtları, kısmi ödeme) ve gelişim takibi.

-- ---------- Modüller ----------
-- Gelişim takibi, günlük raporu açmış paket ve kurumlarda açık başlar.
INSERT INTO plan_features (plan_id, feature)
SELECT plan_id, 'DEVELOPMENT' FROM plan_features WHERE feature = 'DAILY_REPORT'
ON CONFLICT DO NOTHING;
INSERT INTO organization_features (org_id, feature)
SELECT org_id, 'DEVELOPMENT' FROM organization_features WHERE feature = 'DAILY_REPORT'
ON CONFLICT DO NOTHING;

-- ---------- Aylık plan ----------
-- Çocuk başına bir plan: aylık tutar ve ayın ödeme günü (28'i geçmez; her ayda olsun).
CREATE TABLE fee_plans (
    participant_id  UUID PRIMARY KEY REFERENCES participants (id) ON DELETE CASCADE,
    amount_kurus    BIGINT      NOT NULL CHECK (amount_kurus > 0),
    due_day         INT         NOT NULL CHECK (due_day BETWEEN 1 AND 28),
    start_month     DATE        NOT NULL CHECK (extract(day FROM start_month) = 1),
    note            TEXT,
    updated_by      UUID        REFERENCES users (id) ON DELETE SET NULL,
    updated_at      TIMESTAMPTZ NOT NULL
);

-- Aylık plandan üretilen dönem: ayın ilk günü. Tek seferlik dönemlerde (ör. kayıt ücreti) boş.
ALTER TABLE fee_periods ADD COLUMN month DATE CHECK (month IS NULL OR extract(day FROM month) = 1);
CREATE UNIQUE INDEX fee_periods_org_month_idx ON fee_periods (org_id, month) WHERE month IS NOT NULL;

-- Her borcun kendi son ödeme günü olur (çocukların ödeme günü farklı olabilir).
ALTER TABLE fee_charges ADD COLUMN due_date DATE;
UPDATE fee_charges c SET due_date = p.due_date FROM fee_periods p WHERE p.id = c.period_id;
ALTER TABLE fee_charges ALTER COLUMN due_date SET NOT NULL;
CREATE INDEX fee_charges_due_date_idx ON fee_charges (due_date);

-- ---------- Ödemeler ----------
-- Durum (ödendi / bekliyor / gecikti) ödemelerden hesaplanır; ayrıca saklanmaz.
CREATE TABLE fee_payments (
    id            UUID PRIMARY KEY,
    charge_id     UUID        NOT NULL REFERENCES fee_charges (id) ON DELETE CASCADE,
    amount_kurus  BIGINT      NOT NULL CHECK (amount_kurus > 0),
    paid_on       DATE        NOT NULL,
    method        TEXT        CHECK (method IN ('CASH', 'TRANSFER', 'CARD')),
    note          TEXT,
    recorded_by   UUID        REFERENCES users (id) ON DELETE SET NULL,
    recorded_at   TIMESTAMPTZ NOT NULL
);
CREATE INDEX fee_payments_charge_idx ON fee_payments (charge_id);
CREATE INDEX fee_payments_paid_on_idx ON fee_payments (paid_on);

-- Eski "ödendi" işaretleri tam tutarlı birer ödeme kaydı olur (yöntem bilinmediği için boş kalır).
INSERT INTO fee_payments (id, charge_id, amount_kurus, paid_on, method, note, recorded_by, recorded_at)
SELECT gen_random_uuid(), c.id, c.amount_kurus, (c.paid_at AT TIME ZONE o.timezone)::date, NULL, c.payment_note, c.recorded_by, c.paid_at
FROM fee_charges c
JOIN fee_periods p ON p.id = c.period_id
JOIN organizations o ON o.id = p.org_id
WHERE c.paid_at IS NOT NULL;

ALTER TABLE fee_charges DROP COLUMN paid_at, DROP COLUMN payment_note, DROP COLUMN recorded_by;

-- ---------- Gelişim ----------
CREATE TABLE development_assessments (
    id              UUID PRIMARY KEY,
    participant_id  UUID        NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    assessed_on     DATE        NOT NULL,
    assessed_by     UUID        REFERENCES users (id) ON DELETE SET NULL,
    updated_at      TIMESTAMPTZ NOT NULL,
    UNIQUE (participant_id, assessed_on)
);

CREATE TABLE development_items (
    assessment_id  UUID NOT NULL REFERENCES development_assessments (id) ON DELETE CASCADE,
    domain         TEXT NOT NULL CHECK (domain IN ('MOTOR', 'LANGUAGE', 'COGNITIVE', 'SOCIAL_EMOTIONAL', 'SELF_CARE')),
    level          TEXT NOT NULL CHECK (level IN ('EMERGING', 'DEVELOPING', 'ACHIEVED', 'ADVANCED')),
    note           TEXT,
    PRIMARY KEY (assessment_id, domain)
);
