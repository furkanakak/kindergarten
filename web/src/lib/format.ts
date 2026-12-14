/*
 * Biçimlendirme. Sözleşme: para kuruş cinsinden tam sayı, tarih YYYY-MM-DD, an ISO-8601 UTC.
 * Günler kurumun saat diliminde hesaplanır (kullanıcının tarayıcısının değil).
 */

const LOCALE = "tr-TR";

const currency = new Intl.NumberFormat(LOCALE, { style: "currency", currency: "TRY" });

export function formatKurus(amountKurus: number): string {
  return currency.format(amountKurus / 100);
}

/** "1.250,50" ya da "1250" gibi bir girişi kuruşa çevirir; geçersizse null. */
export function parseLiraToKurus(input: string): number | null {
  const normalized = input.trim().replace(/\./g, "").replace(",", ".");
  if (!/^\d+(\.\d{1,2})?$/.test(normalized)) return null;
  return Math.round(Number(normalized) * 100);
}

/** Verilen saat diliminde bugünün tarihi, YYYY-MM-DD. */
export function todayIn(timeZone: string, now: Date = new Date()): string {
  // en-CA biçimi doğrudan YYYY-MM-DD verir.
  return new Intl.DateTimeFormat("en-CA", { timeZone, year: "numeric", month: "2-digit", day: "2-digit" }).format(now);
}

/** YYYY-MM */
export function monthOf(date: string): string {
  return date.slice(0, 7);
}

/** Bir takvim gününe gün ekler (saat diliminden bağımsız, YYYY-MM-DD üzerinde). */
export function addDays(date: string, days: number): string {
  const d = new Date(`${date}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

export function addMonths(month: string, months: number): string {
  const [year, m] = month.split("-").map(Number);
  const d = new Date(Date.UTC(year, m - 1 + months, 1));
  return d.toISOString().slice(0, 7);
}

/** Ayın tüm günleri, YYYY-MM-DD. */
export function daysOfMonth(month: string): string[] {
  const [year, m] = month.split("-").map(Number);
  const count = new Date(Date.UTC(year, m, 0)).getUTCDate();
  return Array.from({ length: count }, (_, i) => `${month}-${String(i + 1).padStart(2, "0")}`);
}

/** Pazartesi = 0 … Pazar = 6 */
export function weekdayIndex(date: string): number {
  return (new Date(`${date}T00:00:00Z`).getUTCDay() + 6) % 7;
}

export function formatDate(date: string, options: Intl.DateTimeFormatOptions = { day: "numeric", month: "long", year: "numeric" }) {
  return new Intl.DateTimeFormat(LOCALE, { ...options, timeZone: "UTC" }).format(new Date(`${date}T00:00:00Z`));
}

export function formatMonth(month: string): string {
  return formatDate(`${month}-01`, { month: "long", year: "numeric" });
}

export function formatWeekday(date: string): string {
  return formatDate(date, { weekday: "long", day: "numeric", month: "long" });
}

export function formatTime(instant: string, timeZone: string): string {
  return new Intl.DateTimeFormat(LOCALE, { timeZone, hour: "2-digit", minute: "2-digit" }).format(new Date(instant));
}

export function formatDateTime(instant: string, timeZone: string): string {
  return new Intl.DateTimeFormat(LOCALE, { timeZone, day: "numeric", month: "long", hour: "2-digit", minute: "2-digit" }).format(
    new Date(instant),
  );
}

/** Bir anın kurum saat dilimindeki takvim günü, YYYY-MM-DD. */
export function dateIn(instant: string, timeZone: string): string {
  return todayIn(timeZone, new Date(instant));
}

/**
 * Kurum saat dilimindeki yerel tarih ve saati (datetime-local girdisi) ISO-8601 UTC'ye çevirir.
 * Saat dilimi farkını o anki ofsete göre bulur; yaz saati geçişlerinde de doğru sonuç verir.
 */
export function zonedLocalToInstant(local: string, timeZone: string): string {
  const asIfUtc = new Date(`${local}:00Z`);
  const offsetMs = zoneOffsetMs(asIfUtc, timeZone);
  const firstGuess = new Date(asIfUtc.getTime() - offsetMs);
  const corrected = new Date(asIfUtc.getTime() - zoneOffsetMs(firstGuess, timeZone));
  return corrected.toISOString();
}

function zoneOffsetMs(at: Date, timeZone: string): number {
  const parts = new Intl.DateTimeFormat("en-US", {
    timeZone,
    hourCycle: "h23",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
  }).formatToParts(at);
  const get = (type: string) => Number(parts.find((p) => p.type === type)?.value);
  const zonedAsUtc = Date.UTC(get("year"), get("month") - 1, get("day"), get("hour"), get("minute"), get("second"));
  return zonedAsUtc - Math.floor(at.getTime() / 1000) * 1000;
}

export function fullName(p: { firstName: string; lastName: string }): string {
  return `${p.firstName} ${p.lastName}`;
}

/** Bayt → "1,2 GB" */
export function formatBytes(bytes: number): string {
  const units = ["B", "KB", "MB", "GB", "TB"];
  let value = bytes;
  let unit = 0;
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024;
    unit++;
  }
  return `${new Intl.NumberFormat("tr-TR", { maximumFractionDigits: unit === 0 ? 0 : 1 }).format(value)} ${units[unit]}`;
}
