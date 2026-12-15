-- Veli profilinden gönderilen davet: hesabı kapatılmış (sistemden çıkarılmış) veliye müdürün açtığı yeni link.
-- guardian_user_id o veli üyeliğidir: aynı hesapla kabul edilirse üyelik yeniden açılır; velinin önceki kullanılmamış
-- linkleri yeni link açılınca iptal edilir.
ALTER TABLE invites ADD COLUMN guardian_user_id UUID REFERENCES users (id) ON DELETE CASCADE;
CREATE INDEX invites_guardian_user_idx ON invites (guardian_user_id) WHERE guardian_user_id IS NOT NULL;
