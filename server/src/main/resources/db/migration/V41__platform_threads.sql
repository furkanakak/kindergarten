-- Platform ↔ kurum yöneticisi konuşması: Platform Yönetimi bir kurumun yöneticisine (müdür) uygulama içi mesaj yazar,
-- yönetici aynı konuşmada cevap verir. Konuşma yönetici başınadır (tek alıcı); çocuk, veli ve ikinci personel yoktur.
ALTER TABLE threads ADD COLUMN platform_recipient_id UUID REFERENCES users (id) ON DELETE CASCADE;
-- Platform tarafının (ekip ortak kutusu) bu konuşmayı en son okuduğu an; okunmamış sayısı buna göre hesaplanır.
ALTER TABLE threads ADD COLUMN platform_read_at TIMESTAMPTZ;
ALTER TABLE threads DROP CONSTRAINT threads_kind_check;
ALTER TABLE threads ADD CONSTRAINT threads_kind_check CHECK (
    (platform_recipient_id IS NULL AND peer_user_id IS NULL AND participant_id IS NOT NULL AND guardian_id IS NOT NULL)
    OR (platform_recipient_id IS NULL AND peer_user_id IS NOT NULL AND participant_id IS NULL AND guardian_id IS NULL
        AND staff_user_id IS NOT NULL AND staff_user_id < peer_user_id)
    OR (platform_recipient_id IS NOT NULL AND peer_user_id IS NULL AND participant_id IS NULL AND guardian_id IS NULL
        AND staff_user_id IS NULL)
);
CREATE UNIQUE INDEX threads_platform_recipient_key ON threads (platform_recipient_id) WHERE platform_recipient_id IS NOT NULL;

-- Platform mesajının göndereni bir platform çalışanıdır (kurum kullanıcısı değil); tam olarak biri dolu olur.
ALTER TABLE messages ALTER COLUMN sender_id DROP NOT NULL;
ALTER TABLE messages ADD COLUMN platform_sender_id UUID REFERENCES platform_users (id);
ALTER TABLE messages ADD CONSTRAINT messages_sender_check CHECK ((sender_id IS NULL) <> (platform_sender_id IS NULL));

-- Görüldü: karşı tarafın mesajı ilk gördüğü an (konuşmayı açınca yazılır). Karşı taraf: veli ↔ personel konuşmasında
-- veli ya da personel, birebir konuşmada öbür kişi, platform konuşmasında platform ya da alıcı yönetici.
ALTER TABLE messages ADD COLUMN seen_at TIMESTAMPTZ;
-- Eski mesajlar: karşı tarafın son okuma anı mesajdan sonraysa o an görüldü sayılır (yaklaşık).
UPDATE messages m SET seen_at = r.last_read_at
FROM threads t, thread_reads r
WHERE t.id = m.thread_id AND r.thread_id = t.id AND r.last_read_at >= m.created_at AND r.user_id <> m.sender_id
  AND (t.guardian_id IS NULL OR ((m.sender_id = t.guardian_id) <> (r.user_id = t.guardian_id)));

-- Platform duyuruları kaldırıldı: platform kurumla yalnızca bu uygulama içi mesajlaşmayla konuşur.
DROP TABLE platform_announcements;
