import { describe, expect, it } from "vitest";
import { loginPathFor, safeReturnPath } from "./return-path";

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

describe("loginPathFor", () => {
  it("Platform Yönetimi kendi girişine, diğerleri kurum girişine gider", () => {
    expect(loginPathFor("/platform/kurumlar/1")).toBe("/platform/giris?donus=%2Fplatform%2Fkurumlar%2F1");
    expect(loginPathFor("/platform")).toBe("/platform/giris?donus=%2Fplatform");
    expect(loginPathFor("/platformlar")).toBe("/giris?donus=%2Fplatformlar");
    expect(loginPathFor("/mesajlar")).toBe("/giris?donus=%2Fmesajlar");
    expect(loginPathFor("/platform/giris")).toBe("/platform/giris");
    expect(loginPathFor("/giris")).toBe("/giris");
  });
});
