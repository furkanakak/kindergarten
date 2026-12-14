-- Uçtan uca denetimde bulunan eksikler.

-- 1) Cihaz token'ı oturuma bağlanır: çıkış yapılınca ya da oturum iptal edilince o cihaza bildirim gitmez.
--    Eski kayıtların oturumu bilinmez; onlar kullanıcının bütün oturumları düşünce silinir.
ALTER TABLE device_tokens ADD COLUMN session_id UUID REFERENCES auth_sessions (id) ON DELETE CASCADE;
CREATE INDEX device_tokens_user_idx ON device_tokens (user_id);
CREATE INDEX device_tokens_session_idx ON device_tokens (session_id) WHERE session_id IS NOT NULL;

-- 2) Sık süzülen sütunlara dizin (liste ekranları kurum büyüdükçe yavaşlamasın).
CREATE INDEX threads_participant_idx ON threads (participant_id, guardian_id);
CREATE INDEX threads_org_idx ON threads (org_id);
CREATE INDEX announcements_org_created_idx ON announcements (org_id, created_at DESC);
CREATE INDEX events_org_starts_idx ON events (org_id, starts_at);
CREATE INDEX polls_org_created_idx ON polls (org_id, created_at DESC);
CREATE INDEX poll_votes_poll_idx ON poll_votes (poll_id);
CREATE INDEX fee_charges_period_idx ON fee_charges (period_id);
CREATE INDEX fee_charges_participant_idx ON fee_charges (participant_id);
CREATE INDEX fee_periods_org_idx ON fee_periods (org_id, due_date DESC);
CREATE INDEX attendance_day_idx ON attendance (day);
CREATE INDEX notifications_user_unread_idx ON notifications (user_id) WHERE read_at IS NULL;
CREATE INDEX media_pending_idx ON media (created_at) WHERE status = 'PENDING';
CREATE INDEX invites_participant_idx ON invites (participant_id);
CREATE INDEX staff_groups_group_idx ON staff_groups (group_id);
CREATE INDEX participants_org_idx ON participants (org_id);
CREATE INDEX auth_sessions_expires_idx ON auth_sessions (expires_at);
