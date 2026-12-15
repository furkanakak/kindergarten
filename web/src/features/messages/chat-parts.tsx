import type { CSSProperties } from "react";
import { addDays, dateIn, formatDate, formatTime, todayIn } from "@/lib/format";

/**
 * Mesajlaşma ekranlarının ortak parçaları (Kurum Paneli mesajları ve Platform Yönetimi › Mesajlar): gün ayracı
 * (Bugün / Dün / tarih), balon biçimi ve kendi mesajındaki gönderildi / görüldü işareti.
 */

/** Gün ayracının metni: "Bugün", "Dün" ya da "14 Aralık 2026". [day] ve [today] YYYY-MM-DD. */
export function dayLabel(day: string, today: string): string {
  if (day === today) return "Bugün";
  if (day === addDays(today, -1)) return "Dün";
  return formatDate(day);
}

/** Bir mesaj listesinde gün ayracı gösterilecek mesajlar (günün ilk mesajı). */
export function dayBreaks<T extends { createdAt: string }>(messages: T[], timeZone: string): Map<number, string> {
  const breaks = new Map<number, string>();
  const today = todayIn(timeZone);
  messages.forEach((m, i) => {
    const day = dateIn(m.createdAt, timeZone);
    if (i === 0 || day !== dateIn(messages[i - 1].createdAt, timeZone)) breaks.set(i, dayLabel(day, today));
  });
  return breaks;
}

/** Balon: kendi mesajı sağda marka renginde, karşı tarafınki solda yüzey renginde. */
export function bubbleStyle(mine: boolean): CSSProperties {
  return {
    justifySelf: mine ? "end" : "start",
    maxWidth: "82%",
    padding: "10px 14px",
    borderRadius: mine ? "18px 18px 6px 18px" : "18px 18px 18px 6px",
    background: mine ? "var(--brand)" : "var(--surface)",
    color: mine ? "var(--on-brand)" : "var(--ink)",
    boxShadow: "var(--sh)",
    border: "var(--bw) solid var(--bc)",
  };
}

/**
 * Balonun altındaki saat ve (kendi mesajında) işaret: tek tik gönderildi, çift tik görüldü (balon yazı renginde,
 * açık ve koyu temada okunur). Görüldüyse
 * üstüne gelince görülme saati görünür.
 */
export function BubbleMeta({ createdAt, mine, seenAt, timeZone }: { createdAt: string; mine: boolean; seenAt?: string | null; timeZone: string }) {
  const seenLabel = seenAt ? `Görüldü ${formatTime(seenAt, timeZone)}` : "Gönderildi";
  return (
    <small className="flex items-center justify-end gap-1" style={{ opacity: 0.85 }}>
      <span style={{ opacity: 0.8 }}>{formatTime(createdAt, timeZone)}</span>
      {mine && (
        <span role="img" aria-label={seenLabel} title={seenLabel} style={{ fontWeight: 800, letterSpacing: "-3px", opacity: seenAt ? 1 : 0.7 }}>
          {seenAt ? "✓✓" : "✓"}
        </span>
      )}
    </small>
  );
}

/** Son kendi mesajının altında: "Görüldü 14:32". */
export function SeenLine({ seenAt, timeZone }: { seenAt: string; timeZone: string }) {
  return <small className="note text-right">Görüldü {formatTime(seenAt, timeZone)}</small>;
}
