import type { Permission, Role } from "@/api/schema";

/*
 * Personel yönetimi kuralları (shared/.../AccessRules.kt ile aynı). Burada yalnızca ekranda neyin
 * gösterileceğine karar verilir; asıl denetim sunucudadır ve aynı kuralı uygular.
 *
 * Personel yönetimi yalnızca müdürdedir. Personele verilebilen yalnızca paketlerdir (muhasebe, servis);
 * diğer yetkiler rolden gelir.
 */

/** Personel hesabı olabilen roller (veli davetle açılır). */
export const STAFF_ROLES: readonly Role[] = ["ADMIN", "TEACHER", "STAFF", "DRIVER"];

/** Müdürün personele verebildiği paketler (shared Permission.packages). */
export const PERMISSION_PACKAGES: readonly Permission[] = ["FEES", "TRANSPORT"];

/** Personel hesabına yalnızca müdür dokunur. Hedef rol, sunucudaki imzayla aynı kalsın diye alınır. */
// eslint-disable-next-line @typescript-eslint/no-unused-vars
export function canManageStaff(actorRole: Role, _targetRole: Role): boolean {
  return actorRole === "ADMIN";
}

/** Açabileceği / atayabileceği roller: yalnızca müdür. */
export function assignableRoles(actorRole: Role): readonly Role[] {
  return actorRole === "ADMIN" ? STAFF_ROLES : [];
}

/** Verebileceği paketler: yalnızca müdür, yalnızca paketler. Kendi izinleri artık belirleyici değil. */
// eslint-disable-next-line @typescript-eslint/no-unused-vars
export function grantablePermissions(actorRole: Role, _actorPermissions: readonly Permission[]): readonly Permission[] {
  return actorRole === "ADMIN" ? PERMISSION_PACKAGES : [];
}
