import type { Permission, Role } from "@/api/schema";
import { permissionValues } from "@/api/schema";

/*
 * Personel yönetimi kuralları (shared/.../AccessRules.kt ile aynı). Burada yalnızca ekranda neyin
 * gösterileceğine karar verilir; asıl denetim sunucudadır ve aynı kuralı uygular.
 */

/** Personel hesabı olabilen roller (veli davetle açılır). */
export const STAFF_ROLES: readonly Role[] = ["ADMIN", "TEACHER", "STAFF", "DRIVER"];

/** Personel yönetimi izni olan kişi bu hesaba dokunabilir mi? Yönetici olmayan yönetici hesabını yönetemez. */
export function canManageStaff(actorRole: Role, targetRole: Role): boolean {
  return actorRole === "ADMIN" || targetRole !== "ADMIN";
}

/** Açabileceği / atayabileceği roller: yönetici olmayan yönetici atayamaz. */
export function assignableRoles(actorRole: Role): readonly Role[] {
  return actorRole === "ADMIN" ? STAFF_ROLES : STAFF_ROLES.filter((r) => r !== "ADMIN");
}

/** Verebileceği izinler: yönetici hepsini, diğerleri yalnızca kendi sahip olduklarını. */
export function grantablePermissions(actorRole: Role, actorPermissions: readonly Permission[]): readonly Permission[] {
  return actorRole === "ADMIN" ? permissionValues : permissionValues.filter((p) => actorPermissions.includes(p));
}
