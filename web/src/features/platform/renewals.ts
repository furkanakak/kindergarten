import type { PlatformOrganizationDto } from "@/api/schema";
import { addDays } from "@/lib/format";

/** Kaç gün kala uyarılır. */
export const RENEWAL_WARNING_DAYS = 7;

export type RenewalAlert = {
  organization: PlatformOrganizationDto;
  kind: "trial" | "subscription";
  endsOn: string;
  /** Bitiş geçmişte mi (bugün dahil değil). */
  expired: boolean;
};

/**
 * Denemesi ya da ödenmiş aboneliği bitmek üzere olan (ya da biten) kurumlar; en yakın bitiş önce.
 * Askıya alınmış ve iptal edilmiş kurumlar listelenmez. Tarihler ISO (YYYY-AA-GG) olduğu için metin karşılaştırması yeterli.
 */
export function renewalAlerts(organizations: PlatformOrganizationDto[], today: string): RenewalAlert[] {
  const horizon = addDays(today, RENEWAL_WARNING_DAYS);
  return organizations
    .flatMap((organization): RenewalAlert[] => {
      const endsOn =
        organization.status === "TRIAL" ? organization.trialEndsAt : organization.status === "ACTIVE" ? organization.paidUntil : null;
      if (!endsOn || endsOn > horizon) return [];
      return [{ organization, kind: organization.status === "TRIAL" ? "trial" : "subscription", endsOn, expired: endsOn < today }];
    })
    .sort((a, b) => a.endsOn.localeCompare(b.endsOn));
}
