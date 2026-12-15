-- Kişinin kendi giriş e-postasını değiştirmesi: yeni adrese giden 6 haneli kod, telefon kodlarıyla aynı tabloda
-- tutulur (amaç EMAIL_CHANGE, konu = hesap kimliği, "phone" sütununda hedef adres). Kodun yalnızca özeti durur.
ALTER TABLE phone_codes DROP CONSTRAINT phone_codes_purpose_check;
ALTER TABLE phone_codes ADD CONSTRAINT phone_codes_purpose_check CHECK (purpose IN ('INVITE', 'PHONE_CHANGE', 'EMAIL_CHANGE'));

-- Hesap düzeyindeki güvenlik kaydı (kuruma değil kişiye aittir): e-posta değişikliği isteği ve onayı.
-- Ayrıntıda adresler maskelidir.
CREATE TABLE account_audit_log (
    id          UUID PRIMARY KEY,
    account_id  UUID        NOT NULL REFERENCES accounts (id) ON DELETE CASCADE,
    action      TEXT        NOT NULL CHECK (action IN ('EMAIL_CHANGE_REQUESTED', 'EMAIL_CHANGED')),
    detail      TEXT,
    -- İşlemi yapan üyelik (oturumun açık olduğu bağlam); üyelik silinirse boş kalır.
    actor_user_id UUID REFERENCES users (id) ON DELETE SET NULL,
    at          TIMESTAMPTZ NOT NULL
);
CREATE INDEX account_audit_log_account_idx ON account_audit_log (account_id, at DESC);
