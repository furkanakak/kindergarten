import { describe, expect, it } from "vitest";
import { brandingStyle, contrastColor, contrastProblems, contrastRatio } from "./brand";

const orman = { primary: "#2F7D6D", onPrimary: "#FFFFFF", secondary: "#7A5C1E", onSecondary: "#FFFFFF", background: "#F7F7F5", surface: "#FFFFFF", onSurface: "#1C1B1F" };

describe("kurum paleti", () => {
  it("kontrast oranı WCAG ile aynı", () => {
    expect(contrastRatio("#000000", "#FFFFFF")).toBeCloseTo(21, 1);
    expect(contrastColor("#2F7D6D")).toBe("#FFFFFF");
    expect(contrastColor("#F2B84B")).toBe("#1C1B1F");
  });

  it("okunaklı paleti kabul eder, okunmayanı açıklar", () => {
    expect(contrastProblems(orman)).toEqual([]);
    const problems = contrastProblems({ ...orman, onSurface: "#BBBBBB" });
    expect(problems).toHaveLength(2);
    expect(problems[0]).toContain("Yazı ile Kart");
    expect(contrastProblems({ ...orman, primary: "kırmızı" })[0]).toContain("Ana renk");
  });

  it("paleti CSS değişkenlerine çevirir, geçersizde varsayılan tema kalır", () => {
    expect(brandingStyle({ palette: orman })?.["--brand"]).toBe("#2F7D6D");
    expect(brandingStyle({ palette: { ...orman, surface: "white" } })).toBeUndefined();
    expect(brandingStyle(undefined)).toBeUndefined();
  });
});
