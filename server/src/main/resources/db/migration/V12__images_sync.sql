-- Profil ve çocuk fotoğrafı, etkinlik kapağı, video küçük resmi; çevrimdışı yoklama eşitlemesi.

ALTER TABLE users ADD COLUMN photo_key TEXT;
ALTER TABLE events ADD COLUMN cover_key TEXT;
ALTER TABLE events ADD COLUMN cover_preset TEXT;
ALTER TABLE media ADD COLUMN thumbnail_key TEXT;

-- Bekleyen görsel yüklemesi: tamamlanınca hedefin (kullanıcı, çocuk, etkinlik, video) görseli olur ve satır silinir.
-- Yarım kalanları bakım işi siler.
CREATE TABLE image_uploads (
    id            UUID PRIMARY KEY,
    org_id        UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    purpose       TEXT        NOT NULL CHECK (purpose IN ('USER_PHOTO', 'PARTICIPANT_PHOTO', 'EVENT_COVER', 'VIDEO_THUMBNAIL')),
    target_id     UUID        NOT NULL,
    storage_key   TEXT        NOT NULL UNIQUE,
    content_type  TEXT        NOT NULL,
    size_bytes    BIGINT      NOT NULL CHECK (size_bytes > 0),
    created_by    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at    TIMESTAMPTZ NOT NULL
);
CREATE INDEX image_uploads_created_idx ON image_uploads (created_at);

-- Uygulanmış çevrimdışı işlemler: aynı opId ikinci kez uygulanmaz. 30 gün sonra bakım işi siler.
CREATE TABLE sync_ops (
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    op_id       TEXT        NOT NULL,
    status      TEXT        NOT NULL,
    conflicts   TEXT        NOT NULL DEFAULT '',
    applied_at  TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, op_id)
);
CREATE INDEX sync_ops_applied_idx ON sync_ops (applied_at);
