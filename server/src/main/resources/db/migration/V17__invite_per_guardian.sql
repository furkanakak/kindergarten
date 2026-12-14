-- Davet çocuk başına değil, kurumdaki veli (numara) başınadır: tek davet o velinin kurumdaki tüm çocuklarını kapsar.
-- Veli kurumda zaten bağlıysa (kardeş sonradan eklendi) davet uygulama içi onaydır: target_user_id o veli üyeliğidir.

CREATE TABLE invite_children (
    code           TEXT NOT NULL REFERENCES invites (code) ON DELETE CASCADE,
    participant_id UUID NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    relation       TEXT NOT NULL,
    PRIMARY KEY (code, participant_id)
);
CREATE INDEX invite_children_participant_idx ON invite_children (participant_id);

INSERT INTO invite_children (code, participant_id, relation)
SELECT code, participant_id, relation FROM invites;

-- Aynı kurumda aynı numaraya açık birden çok davet varsa (eski kural çocuk başınaydı) çocuklar en yeni davette
-- toplanır, eskiler iptal edilir.
INSERT INTO invite_children (code, participant_id, relation)
SELECT k.keep, c.participant_id, c.relation
FROM (
    SELECT code,
           first_value(code) OVER (PARTITION BY org_id, phone ORDER BY created_at DESC, code) AS keep
    FROM invites
    WHERE phone IS NOT NULL AND used_at IS NULL AND canceled_at IS NULL
) k
JOIN invite_children c ON c.code = k.code
WHERE k.code <> k.keep
ON CONFLICT DO NOTHING;

UPDATE invites i SET canceled_at = now()
FROM (
    SELECT code,
           first_value(code) OVER (PARTITION BY org_id, phone ORDER BY created_at DESC, code) AS keep
    FROM invites
    WHERE phone IS NOT NULL AND used_at IS NULL AND canceled_at IS NULL
) k
WHERE i.code = k.code AND k.code <> k.keep;

DROP INDEX invites_open_per_phone_uq;
DROP INDEX invites_participant_idx;
ALTER TABLE invites DROP COLUMN participant_id, DROP COLUMN relation;
ALTER TABLE invites ADD COLUMN target_user_id UUID REFERENCES users (id) ON DELETE CASCADE;

CREATE UNIQUE INDEX invites_open_per_phone_uq ON invites (org_id, phone)
    WHERE phone IS NOT NULL AND used_at IS NULL AND canceled_at IS NULL;
CREATE INDEX invites_target_idx ON invites (target_user_id) WHERE target_user_id IS NOT NULL;

-- Uygulama içi onay yalnızca numarası SMS koduyla doğrulanmış hesaba gider: personel kaydında müdürün yazdığı numara
-- doğrulanmış sayılmaz. Bugüne kadar kodla doğrulanan numara kaydı tutulmadığından eski hesaplar doğrulanmamış başlar.
ALTER TABLE accounts ADD COLUMN phone_verified_at TIMESTAMPTZ;
