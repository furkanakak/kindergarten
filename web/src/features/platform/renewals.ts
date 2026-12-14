import type { PlatformOrganizationDto } from "@/api/schema";
import { addDays } from "@/lib/format";

/** Kaç gün kala uyarılır. */
export const RENEWAL_WARNING_DAYS = 7;

export type RenewalAlert = {
  organization: PlatformOrganizationDto;
  /** deletion: kapatılan kurumun verileri silinecek (bitiş = silme günü). */
  kind: "trial" | "subscription" | "deletion";
  endsOn: string;
  /** Bitiş geçmişte mi (bugün dahil değil). */
  expired: boolean;
};

/**
 * Denemesi ya da ödenmiş aboneliği bitmek üzere olan (ya da biten) kurumlar ve verileri yakında silinecek
 * kapatılmış kurumlar; en yakın tarih önce. Pasif kurumlar listelenmez. Tarihler ISO (YYYY-AA-GG) olduğu için metin
 * karşılaştırması yeterli. [deletionDay] silme anını platformun gününe çevirir.
 */
export function renewalAlerts(
  organizations: PlatformOrganizationDto[],
  today: string,
  deletionDay: (instant: string) => string = (instant) => instant.slice(0, 10),
): RenewalAlert[] {
  const horizon = addDays(today, RENEWAL_WARNING_DAYS);
  return organizations
    .flatMap((organization): RenewalAlert[] => {
      if (organization.status === "CANCELLED") {
        if (!organization.deletionDueAt) return [];
        const day = deletionDay(organization.deletionDueAt);
        return day > horizon ? [] : [{ organization, kind: "deletion", endsOn: day, expired: false }];
      }
      const endsOn =
        organization.status === "TRIAL" ? organization.trialEndsAt : organization.status === "ACTIVE" ? organization.paidUntil : null;
      if (!endsOn || endsOn > horizon) return [];
      return [{ organization, kind: organization.status === "TRIAL" ? "trial" : "subscription", endsOn, expired: endsOn < today }];
    })
    .sort((a, b) => a.endsOn.localeCompare(b.endsOn));
}
