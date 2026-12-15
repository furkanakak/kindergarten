import { describe, expect, it } from "vitest";
import { dayBreaks, dayLabel } from "./chat-parts";

describe("dayLabel", () => {
  it("bugün, dün ve daha eski tarihler", () => {
    expect(dayLabel("2026-12-15", "2026-12-15")).toBe("Bugün");
    expect(dayLabel("2026-12-14", "2026-12-15")).toBe("Dün");
    expect(dayLabel("2026-12-13", "2026-12-15")).toMatch(/13 Aralık 2026/);
    // Ay ve yıl sınırında da "Dün".
    expect(dayLabel("2026-12-31", "2027-01-01")).toBe("Dün");
  });
});

describe("dayBreaks", () => {
  it("yalnızca günün ilk mesajına ayraç koyar (saat dilimine göre)", () => {
    const messages = [
      { createdAt: "2026-12-10T08:00:00Z" },
      { createdAt: "2026-12-10T20:30:00Z" }, // İstanbul'da 23:30, aynı gün
      { createdAt: "2026-12-10T21:30:00Z" }, // İstanbul'da 11 Aralık 00:30
    ];
    const breaks = dayBreaks(messages, "Europe/Istanbul");
    expect([...breaks.keys()]).toEqual([0, 2]);
    expect(breaks.get(2)).toMatch(/11 Aralık/);
  });
});
