import { describe, expect, it } from "vitest";
import type { GuardianSummaryDto } from "@/api/schema";
import { photoProblem } from "@/components/app/profile-photo";
import { filterGuardians } from "./parents-screen";

const child = (firstName: string, lastName: string) => ({ participantId: firstName, firstName, lastName, groupName: "Papatyalar", relation: "Anne" });
const list: GuardianSummaryDto[] = [
  { userId: "1", displayName: "Ayşe Çelik", phone: "+90 532 111 22 33", children: [child("Defne", "Çelik"), child("Can", "Çelik")] },
  { userId: "2", displayName: "Murat Arslan", children: [child("İpek", "Arslan")] },
];

describe("veli araması", () => {
  it("veli ya da çocuk adıyla, Türkçe harflerden bağımsız bulur", () => {
    expect(filterGuardians(list, "ayse").map((g) => g.userId)).toEqual(["1"]);
    expect(filterGuardians(list, "ipek").map((g) => g.userId)).toEqual(["2"]);
    expect(filterGuardians(list, "çelik can").map((g) => g.userId)).toEqual(["1"]);
    expect(filterGuardians(list, "5321112233").map((g) => g.userId)).toEqual(["1"]);
    expect(filterGuardians(list, "  ")).toHaveLength(2);
    expect(filterGuardians(list, "zeynep")).toHaveLength(0);
  });
});

describe("profil fotoğrafı", () => {
  it("yalnızca JPEG, PNG ve WebP, en fazla 5 MB", () => {
    expect(photoProblem({ type: "image/png", size: 1000 })).toBeNull();
    expect(photoProblem({ type: "image/gif", size: 1000 })).not.toBeNull();
    expect(photoProblem({ type: "image/jpeg", size: 6 * 1024 * 1024 })).not.toBeNull();
  });
});
