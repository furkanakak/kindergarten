-- Hesap kişiye, üyelik kuruma aittir.
--
-- accounts: kişinin giriş kimliği (e-posta, şifre). Hiçbir kuruma ait değildir; girişte kurum sorulmaz.
-- users: kişinin bir kurumdaki üyeliği (veli ya da personel, rolü, o kurumun gördüğü ad ve iletişim bilgisi).
-- Bir hesabın birden çok kurumda üyeliği olabilir; her istek tek bir üyelik ("bağlam") adına yapılır ve
-- kurum, sunucunun imzaladığı token'daki üyelikten gelir. Bütün kurum içi yetki denetimleri üyeliği kullanmaya devam eder.

CREATE TABLE accounts (
    id             UUID PRIMARY KEY,
    display_name   TEXT        NOT NULL,
    email          TEXT,
    phone          TEXT,
    password_hash  TEXT,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_login_at  TIMESTAMPTZ
);
CREATE UNIQUE INDEX accounts_email_uq ON accounts (lower(email)) WHERE email IS NOT NULL;

-- Bugüne kadar her kullanıcı tek kurumluydu: her üyelik kendi hesabını alır (aynı kimlikle).
ALTER TABLE users ADD COLUMN account_id UUID;
UPDATE users SET account_id = id;
INSERT INTO accounts (id, display_name, email, phone, password_hash, created_at, last_login_at)
SELECT id, display_name, email, phone, password_hash, created_at, last_login_at FROM users;
ALTER TABLE users ALTER COLUMN account_id SET NOT NULL;
ALTER TABLE users ADD CONSTRAINT users_account_fk FOREIGN KEY (account_id) REFERENCES accounts (id) ON DELETE CASCADE;
CREATE INDEX users_account_idx ON users (account_id);
-- Bir hesabın bir kurumda en fazla bir veli ve bir personel üyeliği olur.
CREATE UNIQUE INDEX users_account_org_kind_uq ON users (account_id, org_id, (role = 'GUARDIAN'));

-- Şifre artık hesaptadır; üyelikteki e-posta kurumun gördüğü iletişim bilgisidir (benzersiz olması gerekmez).
ALTER TABLE users DROP COLUMN password_hash;
DROP INDEX users_email_uq;

-- Oturum bir cihazda açılmış hesap oturumudur; bağlam (üyelik) değişince aynı oturumla yeni token verilir.
ALTER TABLE auth_sessions ADD COLUMN account_id UUID REFERENCES accounts (id) ON DELETE CASCADE;
UPDATE auth_sessions SET account_id = user_id WHERE user_id IS NOT NULL;
ALTER TABLE auth_sessions DROP CONSTRAINT IF EXISTS auth_sessions_check;
ALTER TABLE auth_sessions ADD CONSTRAINT auth_sessions_owner_check CHECK ((account_id IS NULL) <> (platform_user_id IS NULL));
CREATE INDEX auth_sessions_account_idx ON auth_sessions (account_id) WHERE revoked_at IS NULL;

-- Cihaz (push) token'ı hesaba aittir: cihaz kişinin bütün kurumlarındaki bildirimleri alır.
ALTER TABLE device_tokens ADD COLUMN account_id UUID REFERENCES accounts (id) ON DELETE CASCADE;
UPDATE device_tokens SET account_id = user_id;
ALTER TABLE device_tokens ALTER COLUMN account_id SET NOT NULL;
CREATE INDEX device_tokens_account_idx ON device_tokens (account_id);

-- Kurum rengi logodan önerilir; müdür paletten başka renk seçene kadar otomatik kalır.
ALTER TABLE organizations ADD COLUMN palette_auto BOOLEAN NOT NULL DEFAULT TRUE;
UPDATE organizations SET palette_auto = FALSE WHERE palette_id IS NOT NULL OR brand_palette IS NOT NULL;
ALTER TABLE organizations ADD COLUMN logo_color TEXT;
