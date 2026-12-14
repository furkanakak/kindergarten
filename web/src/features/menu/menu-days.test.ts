import { describe, expect, it } from "vitest";
import { firstWeekdayFrom, menuDates, stepWeekday } from "./menu-days";

describe("yemek listesi günleri", () => {
  it("hafta sonu sonraki pazartesiyle açılır", () => {
    expect(firstWeekdayFrom("2026-12-13")).toBe("2026-12-14"); // pazar
    expect(firstWeekdayFrom("2026-12-14")).toBe("2026-12-14");
  });

  it("önceki / sonraki gün hafta sonunu atlar ve ay sınırını geçer", () => {
    expect(stepWeekday("2026-12-11", 1)).toBe("2026-12-14");
    expect(stepWeekday("2026-12-14", -1)).toBe("2026-12-11");
    expect(stepWeekday("2026-12-31", 1)).toBe("2027-01-01");
  });

  it("çipler hafta içi günler, menüsü olan hafta sonu da", () => {
    const dates = menuDates("2026-12", ["2026-12-12"]);
    expect(dates).toContain("2026-12-12");
    expect(dates).not.toContain("2026-12-13");
    expect(dates).toHaveLength(24);
  });
});
