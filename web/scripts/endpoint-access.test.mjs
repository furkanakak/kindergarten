import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { buildAccessTable, parseAccessNotes } from "./endpoint-access.mjs";

const enums = { roles: ["ADMIN", "TEACHER", "GUARDIAN"], permissions: ["FEES"], features: ["ATTENDANCE", "FEES"] };

describe("parseAccessNotes", () => {
  it("rol, izin ve modülü okur", () => {
    expect(parseAccessNotes("Roller: ADMIN, TEACHER · Modül: ATTENDANCE", enums)).toEqual({
      roles: ["ADMIN", "TEACHER"],
      permission: null,
      feature: "ATTENDANCE",
    });
    expect(parseAccessNotes("İzin: FEES · Modül: FEES", enums)).toEqual({ roles: null, permission: "FEES", feature: "FEES" });
  });

  it("açıklama yoksa kısıt yoktur", () => {
    expect(parseAccessNotes(undefined, enums)).toEqual({ roles: null, permission: null, feature: null });
    expect(parseAccessNotes("KVKK onayı beklenirken de çağrılabilir", enums)).toEqual({ roles: null, permission: null, feature: null });
  });

  it("tanımadığı not ya da değer görünce durur (sözleşme değişmiş demektir)", () => {
    expect(() => parseAccessNotes("Kota: 5", enums)).toThrow(/Tanınmayan/);
    expect(() => parseAccessNotes("Roller: DIRECTOR", enums)).toThrow(/bilinmeyen değer/);
  });
});

describe("buildAccessTable", () => {
  it("gerçek sözleşmedeki her uç noktayı çözer", () => {
    const openapi = JSON.parse(readFileSync(new URL("../../api/openapi.json", import.meta.url), "utf8"));
    const table = buildAccessTable(openapi);
    expect(table["PUT /api/groups/{groupId}/attendance"]).toEqual({ authenticated: true, roles: ["ADMIN", "TEACHER"], permission: null, feature: "ATTENDANCE" });
    expect(table["POST /api/auth/login"].authenticated).toBe(false);
  });
});
