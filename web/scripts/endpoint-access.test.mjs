import { describe, expect, it } from "vitest";
import { buildAccessTable, buildEnumLabels } from "./endpoint-access.mjs";

const schemas = {
  Role: { type: "string", enum: ["ADMIN", "TEACHER"], "x-enum-labels": { ADMIN: "Yönetici", TEACHER: "Öğretmen" } },
  Permission: { type: "string", enum: ["FEES"], "x-enum-labels": { FEES: "Aidat yönetimi" } },
  Feature: { type: "string", enum: ["ATTENDANCE"], "x-enum-labels": { ATTENDANCE: "Yoklama" } },
  StaffModule: { type: "string", enum: ["ATTENDANCE"], "x-enum-labels": { ATTENDANCE: "Yoklama" } },
  PlatformRole: { type: "string", enum: ["ADMIN", "SUPPORT"], "x-enum-labels": { ADMIN: "Yönetici", SUPPORT: "Destek" } },
};

function openapi(operation) {
  return { components: { schemas }, paths: { "/api/x": { get: operation } } };
}

describe("buildAccessTable", () => {
  it("makine okunur alanlardan kural çıkarır", () => {
    const table = buildAccessTable(openapi({
      security: [{ bearer: [] }], "x-realm": "organization",
      "x-kres-roles": ["ADMIN", "TEACHER"], "x-kres-feature": "ATTENDANCE", "x-kres-module": "ATTENDANCE",
    }));
    expect(table["GET /api/x"]).toEqual({
      authenticated: true, realm: "organization", roles: ["ADMIN", "TEACHER"], permission: null, feature: "ATTENDANCE",
      module: "ATTENDANCE", platformRoles: null,
    });
  });

  it("platform uçlarını ayırır", () => {
    const table = buildAccessTable(openapi({ security: [{ bearer: [] }], "x-realm": "platform", "x-kres-platform-roles": ["SUPPORT"] }));
    expect(table["GET /api/x"]).toMatchObject({ realm: "platform", roles: null, platformRoles: ["SUPPORT"] });
  });

  it("bilinmeyen değerde hata verir", () => {
    expect(() => buildAccessTable(openapi({ "x-kres-roles": ["DIRECTOR"] }))).toThrow(/bilinmeyen değer/);
    expect(() => buildAccessTable(openapi({ "x-realm": "galaxy" }))).toThrow(/bilinmeyen değer/);
  });
});

describe("buildEnumLabels", () => {
  it("her enum için etiket tablosu üretir", () => {
    expect(buildEnumLabels({ components: { schemas } }).Role).toEqual({ ADMIN: "Yönetici", TEACHER: "Öğretmen" });
  });

  it("etiketi eksik enum'da hata verir", () => {
    const broken = { components: { schemas: { Mood: { type: "string", enum: ["HAPPY", "SICK"], "x-enum-labels": { HAPPY: "Neşeli" } } } } };
    expect(() => buildEnumLabels(broken)).toThrow(/SICK/);
  });
});
