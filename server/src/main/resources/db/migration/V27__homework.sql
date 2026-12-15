-- Ödev takibi: öğretmen sınıfa ya da sınıftan seçtiği çocuklara ödev verir (başlık, açıklama, fotoğraflar, isteğe
-- bağlı teslim günü); veli çocuğu için "Yaptık" işaretler, geri alabilir, isteğe bağlı bir fotoğraf ekler. Not yok.

-- ---------- Modül ----------
-- Ödev takibi, anketi açmış paket ve kurumlarda açık başlar (iletişim modülleriyle aynı paket).
INSERT INTO plan_features (plan_id, feature)
SELECT plan_id, 'HOMEWORK' FROM plan_features WHERE feature = 'POLLS'
ON CONFLICT DO NOTHING;
INSERT INTO organization_features (org_id, feature)
SELECT org_id, 'HOMEWORK' FROM organization_features WHERE feature = 'POLLS'
ON CONFLICT DO NOTHING;

-- ---------- Ödev ----------
CREATE TABLE homework (
    id           UUID PRIMARY KEY,
    org_id       UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    group_id     UUID        NOT NULL REFERENCES groups (id) ON DELETE CASCADE,
    title        TEXT        NOT NULL,
    description  TEXT        NOT NULL DEFAULT '',
    due_date     DATE,
    -- Bütün sınıfa mı verildi; hedef çocuklar her durumda homework_targets'ta (verildiği andaki sınıf).
    whole_class  BOOLEAN     NOT NULL,
    created_by   UUID        REFERENCES users (id) ON DELETE SET NULL,
    created_at   TIMESTAMPTZ NOT NULL
);
CREATE INDEX homework_org_idx ON homework (org_id, created_at DESC);
CREATE INDEX homework_group_idx ON homework (group_id, created_at DESC);

-- Ödevin verildiği çocuklar. Çocuk kalıcı silinince (KVKK) satırı ve işaretleri de gider.
CREATE TABLE homework_targets (
    homework_id     UUID NOT NULL REFERENCES homework (id) ON DELETE CASCADE,
    participant_id  UUID NOT NULL REFERENCES participants (id) ON DELETE CASCADE,
    PRIMARY KEY (homework_id, participant_id)
);
CREATE INDEX homework_targets_participant_idx ON homework_targets (participant_id);

-- Öğretmenin eklediği fotoğraflar. ready = false: yükleme linki verildi, henüz tamamlanmadı (gösterilmez).
CREATE TABLE homework_photos (
    id            UUID PRIMARY KEY,
    homework_id   UUID        NOT NULL REFERENCES homework (id) ON DELETE CASCADE,
    storage_key   TEXT        NOT NULL UNIQUE,
    content_type  TEXT        NOT NULL,
    size_bytes    BIGINT      NOT NULL CHECK (size_bytes > 0),
    ready         BOOLEAN     NOT NULL DEFAULT false,
    created_by    UUID        REFERENCES users (id) ON DELETE SET NULL,
    created_at    TIMESTAMPTZ NOT NULL
);
CREATE INDEX homework_photos_homework_idx ON homework_photos (homework_id, created_at);

-- Velinin "Yaptık" işareti: çocuk başına bir satır (geri alınınca silinir). İsteğe bağlı tek fotoğraf; yeni fotoğraf
-- tamamlanana kadar pending_* alanlarında bekler.
CREATE TABLE homework_completions (
    id                  UUID PRIMARY KEY,
    homework_id         UUID        NOT NULL,
    participant_id      UUID        NOT NULL,
    done_by             UUID        REFERENCES users (id) ON DELETE SET NULL,
    done_at             TIMESTAMPTZ NOT NULL,
    photo_key           TEXT,
    pending_photo_key   TEXT,
    pending_photo_size  BIGINT,
    UNIQUE (homework_id, participant_id),
    FOREIGN KEY (homework_id, participant_id) REFERENCES homework_targets (homework_id, participant_id) ON DELETE CASCADE
);
CREATE INDEX homework_completions_participant_idx ON homework_completions (participant_id);
