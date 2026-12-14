import { describe, expect, it } from "vitest";
import { addDays, addMonths, daysOfMonth, formatKurus, parseLiraToKurus, todayIn, weekdayIndex, zonedLocalToInstant } from "./format";

describe("para", () => {
  it("kuruşu TL olarak yazar", () => {
    expect(formatKurus(750050).replace(/\s/g, " ")).toBe("₺7.500,50");
  });

  it("TL girişini kuruşa çevirir", () => {
    expect(parseLiraToKurus("7.500")).toBe(750000);
    expect(parseLiraToKurus("7500,5")).toBe(750050);
    expect(parseLiraToKurus("12,345")).toBeNull();
    expect(parseLiraToKurus("abc")).toBeNull();
  });
});

describe("tarih", () => {
  it("bugünü kurumun saat diliminde hesaplar", () => {
    // UTC 22:30, İstanbul'da ertesi gün 01:30.
    expect(todayIn("Europe/Istanbul", new Date("2026-12-13T22:30:00Z"))).toBe("2026-12-14");
    expect(todayIn("UTC", new Date("2026-12-13T22:30:00Z"))).toBe("2026-12-13");
  });

  it("gün ve ay aritmetiği", () => {
    expect(addDays("2026-12-31", 1)).toBe("2027-01-01");
    expect(addMonths("2026-12", 1)).toBe("2027-01");
    expect(daysOfMonth("2028-02")).toHaveLength(29);
    expect(weekdayIndex("2026-12-14")).toBe(0); // Pazartesi
  });

  it("kurum saatini UTC ana çevirir", () => {
    expect(zonedLocalToInstant("2026-12-14T10:00", "Europe/Istanbul")).toBe("2026-12-14T07:00:00.000Z");
    expect(zonedLocalToInstant("2026-07-01T10:00", "Europe/Berlin")).toBe("2026-07-01T08:00:00.000Z");
  });
});
