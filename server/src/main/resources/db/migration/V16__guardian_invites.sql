-- Her velinin daveti kendi numarasına bağlıdır; müdür daveti yeniden gönderebilir ya da iptal edebilir.
ALTER TABLE invites ADD COLUMN phone TEXT;
ALTER TABLE invites ADD COLUMN guardian_name TEXT;
ALTER TABLE invites ADD COLUMN canceled_at TIMESTAMPTZ;

-- Aynı çocuk ve aynı numara için en çok bir açık (kullanılmamış, iptal edilmemiş) davet. Yenisi açılınca eskisi iptal edilir.
CREATE UNIQUE INDEX invites_open_per_phone_uq ON invites (participant_id, phone)
    WHERE phone IS NOT NULL AND used_at IS NULL AND canceled_at IS NULL;

-- SMS doğrulama kodları: davet kabulü (subject = davet kodu) ve numara değiştirme (subject = hesap kimliği).
-- Kodun kendisi saklanmaz, yalnızca özeti; 10 dakika geçerli, en çok 5 deneme, tek kullanımlık.
CREATE TABLE phone_codes (
    id          UUID PRIMARY KEY,
    purpose     TEXT NOT NULL CHECK (purpose IN ('INVITE', 'PHONE_CHANGE')),
    subject     TEXT NOT NULL,
    phone       TEXT NOT NULL,
    code_hash   TEXT NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    expires_at  TIMESTAMPTZ NOT NULL,
    attempts    INT NOT NULL DEFAULT 0,
    consumed_at TIMESTAMPTZ
);
CREATE INDEX phone_codes_subject_idx ON phone_codes (purpose, subject, created_at DESC);

-- Oturum ve cihaz hesaba aittir: bir kurum üyeliği (ör. kurum kalıcı silinince) silindiğinde hesabın başka
-- kurumlardaki oturumu ve cihaz kaydı silinmez; yalnızca üyelik bağı boşalır.
ALTER TABLE auth_sessions DROP CONSTRAINT auth_sessions_user_id_fkey;
ALTER TABLE auth_sessions ADD CONSTRAINT auth_sessions_user_id_fkey FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE SET NULL;
ALTER TABLE device_tokens ALTER COLUMN user_id DROP NOT NULL;
ALTER TABLE device_tokens DROP CONSTRAINT device_tokens_user_id_fkey;
ALTER TABLE device_tokens ADD CONSTRAINT device_tokens_user_id_fkey FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE SET NULL;
