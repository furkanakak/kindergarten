import { describe, expect, it } from "vitest";
import type { ContextDto } from "@/api/schema";
import { contextLabel } from "./contexts";

const org = (name: string) => ({ id: name, name, logoUrl: `https://cdn.test/${name}.png`, brandVersion: 1 });

describe("contextLabel", () => {
  it("veli bağlamında çocukların adlarını gösterir", () => {
    const c: ContextDto = { membershipId: "m1", role: "GUARDIAN", organization: org("Papatya"), children: [{ id: "a", firstName: "Defne", lastName: "Çelik" }, { id: "b", firstName: "Kerem", lastName: "Çelik" }], unreadNotifications: 0, current: true };
    expect(contextLabel(c)).toBe("Papatya · Defne, Kerem");
  });

  it("personel bağlamında rolü gösterir", () => {
    const c: ContextDto = { membershipId: "m2", role: "TEACHER", organization: org("Lale"), children: [], unreadNotifications: 0, current: false };
    expect(contextLabel(c)).toBe("Lale · Öğretmen");
  });
});
