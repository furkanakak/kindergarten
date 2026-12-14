import { addDays, daysOfMonth, monthOf, weekdayIndex } from "@/lib/format";

/** Hafta içi mi (kreşler hafta sonu kapalı). */
export const isWeekday = (date: string) => weekdayIndex(date) < 5;

/** Hafta sonuysa sonraki pazartesi; yemek listesi bugünle (hafta sonu ise pazartesiyle) açılır. */
export function firstWeekdayFrom(date: string): string {
  let d = date;
  while (!isWeekday(d)) d = addDays(d, 1);
  return d;
}

/** Önceki (-1) ya da sonraki (+1) hafta içi gün; ay sınırını geçer. */
export function stepWeekday(date: string, delta: 1 | -1): string {
  let d = addDays(date, delta);
  while (!isWeekday(d)) d = addDays(d, delta);
  return d;
}

/** Ayın gün çipleri: hafta içi günler, hafta sonu menüsü girilmişse o gün de. */
export function menuDates(month: string, withMenu: Iterable<string> = []): string[] {
  const extra = new Set([...withMenu].filter((d) => monthOf(d) === month));
  return daysOfMonth(month).filter((d) => isWeekday(d) || extra.has(d));
}
