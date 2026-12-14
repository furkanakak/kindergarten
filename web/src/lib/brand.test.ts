import { describe, expect, it } from "vitest";
import { brandStyle, contrastColor } from "./brand";

describe("kurum rengi", () => {
  it("koyu renk üzerinde beyaz, açık renk üzerinde koyu yazı", () => {
    expect(contrastColor("#2F7D6D")).toBe("#ffffff");
    expect(contrastColor("#F2B84B")).toBe("#1c1917");
  });

  it("geçersiz rengi yok sayar", () => {
    expect(brandStyle("red")).toBeUndefined();
    expect(brandStyle(undefined)).toBeUndefined();
  });
});
