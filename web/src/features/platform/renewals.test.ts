import { describe, expect, it } from "vitest";
import type { PlatformOrganizationDto } from "@/api/schema";
import { renewalAlerts } from "./renewals";

const org = (id: string, extra: Partial<PlatformOrganizationDto>) =>
  ({ id, name: id, status: "ACTIVE", usage: { participants: 0, guardians: 0, activeGuardians30d: 0, storageBytes: 0 }, ...extra }) as PlatformOrganizationDto;

describe("renewalAlerts", () => {
  it("7 gün içinde biten deneme ve abonelikleri, en yakını önce listeler", () => {
    const alerts = renewalAlerts(
      [
        org("uzak", { status: "TRIAL", trialEndsAt: "2026-12-30" }),
        org("deneme", { status: "TRIAL", trialEndsAt: "2026-12-20" }),
        org("abone", { status: "ACTIVE", paidUntil: "2026-12-16" }),
        org("bitmis", { status: "TRIAL", trialEndsAt: "2026-12-10" }),
        org("askida", { status: "SUSPENDED", trialEndsAt: "2026-12-15", paidUntil: "2026-12-15" }),
        org("tarihsiz", { status: "ACTIVE" }),
      ],
      "2026-12-14",
    );
    expect(alerts.map((a) => [a.organization.id, a.kind, a.expired])).toEqual([
      ["bitmis", "trial", true],
      ["abone", "subscription", false],
      ["deneme", "trial", false],
    ]);
  });

  it("verileri 7 gün içinde silinecek kapatılmış kurumları da gösterir", () => {
    const alerts = renewalAlerts(
      [
        org("yakinda", { status: "CANCELLED", deletionDueAt: "2026-12-17T21:30:00Z" }),
        org("uzakta", { status: "CANCELLED", deletionDueAt: "2027-01-10T09:00:00Z" }),
      ],
      "2026-12-14",
      // İstanbul'da 17 Aralık 21:30 UTC, 18 Aralık'tır.
      (instant) => (instant.startsWith("2026-12-17T21") ? "2026-12-18" : instant.slice(0, 10)),
    );
    expect(alerts.map((a) => [a.organization.id, a.kind, a.endsOn])).toEqual([["yakinda", "deletion", "2026-12-18"]]);
  });
});
