-- Gönderi: bir ya da birden fazla fotoğraf / video, açıklama ve kitle (sınıflar ya da tüm okul).
-- Eskiden her medya kendi başına bir paylaşımdı ve veli yalnızca çocuğunun etiketli olduğu medyayı görürdü.
-- Artık kitle sınıf düzeyindedir: gönderi seçilen sınıfların (ya da tüm okulun) velilerine görünür.
CREATE TABLE posts (
    id            UUID PRIMARY KEY,
    org_id        UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    caption       TEXT,
    whole_school  BOOLEAN     NOT NULL DEFAULT FALSE,
    -- Eski (V39 öncesi) paylaşım: veliye yalnızca etiketli çocuğunun velisi olarak görünür (KVKK: göç kitleyi genişletmez).
    tagged_only   BOOLEAN     NOT NULL DEFAULT FALSE,
    status        TEXT        NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'READY')),
    uploaded_by   UUID        NOT NULL REFERENCES users (id),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX posts_org_created_idx ON posts (org_id, created_at DESC, id DESC);

CREATE TABLE post_groups (
    post_id   UUID NOT NULL REFERENCES posts (id) ON DELETE CASCADE,
    group_id  UUID NOT NULL REFERENCES groups (id) ON DELETE CASCADE,
    PRIMARY KEY (post_id, group_id)
);
CREATE INDEX post_groups_group_idx ON post_groups (group_id);

ALTER TABLE media ADD COLUMN post_id UUID REFERENCES posts (id) ON DELETE CASCADE;
ALTER TABLE media ADD COLUMN position INT NOT NULL DEFAULT 0;
-- Gönderinin kitlesi post_groups'tadır; birden çok sınıfa ya da tüm okula giden medyanın tek sınıfı yoktur.
ALTER TABLE media ALTER COLUMN group_id DROP NOT NULL;

-- Eski her medya tek öğeli bir gönderi olur (aynı kimlikle). Kitlesi değişmez: personel için medyanın sınıfı,
-- veli için yalnızca etiketli çocuklarının velileri (tagged_only). Etiketler korunur.
INSERT INTO posts (id, org_id, caption, whole_school, tagged_only, status, uploaded_by, created_at)
SELECT id, org_id, caption, FALSE, TRUE, status, uploaded_by, created_at FROM media;

INSERT INTO post_groups (post_id, group_id)
SELECT id, group_id FROM media WHERE group_id IS NOT NULL;

UPDATE media SET post_id = id, caption = NULL;
ALTER TABLE media ALTER COLUMN post_id SET NOT NULL;
CREATE INDEX media_post_idx ON media (post_id, position);
