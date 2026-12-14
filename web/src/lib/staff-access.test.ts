import { describe, expect, it } from "vitest";
import { assignableRoles, canManageStaff, grantablePermissions } from "./staff-access";

describe("personel yönetimi kuralları", () => {
  it("personel hesabına yalnızca müdür dokunur", () => {
    expect(canManageStaff("ADMIN", "ADMIN")).toBe(true);
    expect(canManageStaff("ADMIN", "STAFF")).toBe(true);
    expect(canManageStaff("TEACHER", "STAFF")).toBe(false);
  });

  it("rolleri yalnızca müdür atar", () => {
    expect(assignableRoles("ADMIN")).toContain("ADMIN");
    expect(assignableRoles("ADMIN")).toContain("DRIVER");
    expect(assignableRoles("TEACHER")).toEqual([]);
  });

  it("yalnızca paketler verilir", () => {
    expect(grantablePermissions("ADMIN", [])).toEqual(["FEES", "TRANSPORT"]);
    expect(grantablePermissions("TEACHER", ["ENROLLMENT"])).toEqual([]);
  });
});
