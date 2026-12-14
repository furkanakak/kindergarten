import { describe, expect, it } from "vitest";
import { safeReturnPath } from "./return-path";

describe("safeReturnPath", () => {
  it("yalnızca site içi yollara döner", () => {
    expect(safeReturnPath("/aidat")).toBe("/aidat");
    expect(safeReturnPath("//evil.example")).toBe("/");
    expect(safeReturnPath("/\\evil.example")).toBe("/");
    expect(safeReturnPath("https://evil.example")).toBe("/");
    expect(safeReturnPath(null)).toBe("/");
  });

  it("Platform Yönetimi girişi yalnızca /platform altına döner", () => {
    expect(safeReturnPath("/platform/kurumlar", "/platform")).toBe("/platform/kurumlar");
    expect(safeReturnPath("/aidat", "/platform")).toBe("/platform");
    expect(safeReturnPath("/platformx", "/platform")).toBe("/platform");
    expect(safeReturnPath(null, "/platform")).toBe("/platform");
  });
});
