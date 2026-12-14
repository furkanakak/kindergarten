import { describe, expect, it } from "vitest";
import { assignableRoles, canManageStaff, grantablePermissions } from "./staff-access";

describe("personel yönetimi kuralları", () => {
  it("yönetici olmayan yönetici hesabına dokunamaz", () => {
    expect(canManageStaff("ADMIN", "ADMIN")).toBe(true);
    expect(canManageStaff("TEACHER", "ADMIN")).toBe(false);
    expect(canManageStaff("TEACHER", "STAFF")).toBe(true);
  });

  it("yönetici olmayan yönetici atayamaz", () => {
    expect(assignableRoles("ADMIN")).toContain("ADMIN");
    expect(assignableRoles("TEACHER")).not.toContain("ADMIN");
    expect(assignableRoles("TEACHER")).toContain("DRIVER");
  });

  it("yalnızca sahip olunan izin verilebilir", () => {
    expect(grantablePermissions("ADMIN", [])).toContain("FEES");
    expect(grantablePermissions("TEACHER", ["STAFF"])).toEqual(["STAFF"]);
  });
});
