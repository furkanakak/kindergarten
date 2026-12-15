-- Tanıtım sitesindeki "İletişime geçin" formundan gelen talepler. Kurum verisi değildir (kurum bağı yok);
-- yalnızca Platform Yönetimi'ndeki "Talepler / İletişim" kutusunda görünür. Ad ve mesaj zorunlu,
-- telefon ya da e-postadan en az biri yazılır.
CREATE TABLE contact_requests (
    id                UUID        PRIMARY KEY,
    name              TEXT        NOT NULL,
    organization_name TEXT,
    phone             TEXT,
    email             TEXT,
    message           TEXT        NOT NULL,
    status            TEXT        NOT NULL DEFAULT 'NEW' CHECK (status IN ('NEW', 'CALLED', 'DONE')),
    created_at        TIMESTAMPTZ NOT NULL,
    updated_at        TIMESTAMPTZ,
    updated_by        UUID        REFERENCES platform_users (id) ON DELETE SET NULL,
    CHECK (phone IS NOT NULL OR email IS NOT NULL)
);

CREATE INDEX contact_requests_created_at ON contact_requests (created_at DESC);
