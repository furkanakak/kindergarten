-- Aidatın yeniden tasarımı: aylık borçları sunucu kendisi yazar ("ayı oluştur" kalktı).
-- Ödeme günü artık 1-31 olabilir; ayda o gün yoksa (ör. Şubat'ın 30'u) ayın son günü son ödeme günüdür.
ALTER TABLE fee_plans DROP CONSTRAINT IF EXISTS fee_plans_due_day_check;
ALTER TABLE fee_plans ADD CONSTRAINT fee_plans_due_day_check CHECK (due_day BETWEEN 1 AND 31);

-- "Hepsine hatırlat" ve aidat geçmişi aya ve çocuğa göre süzer.
CREATE INDEX IF NOT EXISTS fee_charges_participant_due_idx ON fee_charges (participant_id, due_date DESC);
