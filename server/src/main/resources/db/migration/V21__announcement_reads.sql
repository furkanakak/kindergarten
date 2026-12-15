-- Duyuru okundu bilgisi: velinin bir duyuruyu ilk gördüğü an. Veli + duyuru başına tek kayıt; yeniden görmek
-- ilk zamanı değiştirmez. Duyuru ya da kullanıcı silinince kayıt da silinir.
CREATE TABLE announcement_reads (
    announcement_id UUID        NOT NULL REFERENCES announcements (id) ON DELETE CASCADE,
    user_id         UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    seen_at         TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (announcement_id, user_id)
);

CREATE INDEX announcement_reads_user ON announcement_reads (user_id);
