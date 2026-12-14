import { endpointAccess, type Endpoint } from "@/api/access.generated";
import type { Feature, MeResponse, Permission, PlatformRole, Role, StaffModule } from "@/api/schema";

/**
 * Arayüzün "bunu göstermeli miyim?" sorusu. Kurallar sunucu sözleşmesinden üretilen tablodan gelir;
 * burada yeni kural yazılmaz. Gizlemek yalnızca kolaylıktır: yetkiyi her zaman sunucu denetler.
 */
export interface Viewer {
  role: Role;
  /** Birleşik roller (servis paketli öğretmen: TEACHER + DRIVER). Verilmezse yalnızca temel rol. */
  roles?: readonly Role[];
  permissions: readonly Permission[];
  features: readonly Feature[];
  /** Personelin açık modülleri (rol, paket ve müdürün kişiye özel açtıkları). Veli için boş: velide modül denetimi yok. */
  modules?: readonly StaffModule[];
}

export function viewerOf(me: MeResponse): Viewer {
  return {
    role: me.user.role,
    roles: me.user.roles ?? [me.user.role],
    permissions: me.user.permissions ?? [],
    features: me.enabledFeatures,
    modules: me.user.modules ?? [],
  };
}

/** Kullanıcı bu uç noktayı çağırabilir mi (rol, izin ve kurumun açtığı modül)? */
export function can(viewer: Viewer, endpoint: Endpoint): boolean {
  const rule = endpointAccess[endpoint];
  if (rule.realm !== "organization") return false; // Platform uçları kurum oturumuyla çağrılamaz.
  const roles = viewer.roles ?? [viewer.role];
  if (rule.roles && !roles.some((r) => (rule.roles as readonly Role[]).includes(r))) return false;
  if (rule.permission && !viewer.permissions.includes(rule.permission)) return false;
  if (rule.feature && !viewer.features.includes(rule.feature)) return false;
  if (rule.module && !isGuardian(viewer) && !(viewer.modules ?? []).includes(rule.module)) return false;
  return true;
}

export function isGuardian(viewer: Viewer): boolean {
  return viewer.role === "GUARDIAN";
}

export function hasFeature(viewer: Viewer, feature: Feature): boolean {
  return viewer.features.includes(feature);
}

export function hasPermission(viewer: Viewer, permission: Permission): boolean {
  return viewer.permissions.includes(permission);
}

/** Platform Yönetimi: bu platform rolü uç noktayı çağırabilir mi? Kurum uçları her zaman hayır. */
export function canPlatform(role: PlatformRole, endpoint: Endpoint): boolean {
  const rule = endpointAccess[endpoint];
  if (rule.realm !== "platform") return false;
  return !rule.platformRoles || (rule.platformRoles as readonly PlatformRole[]).includes(role);
}

/**
 * Veli listesi ve veli ayrıntısı (personel): çocuk ayrıntısını açabilen personel. Paketli personel (muhasebe) kayıt ya
 * da servis izniyle açar (sunucudaki AccessRules.canOpenParticipant ile aynı kural); servis yalnız rotasının velilerini görür.
 */
export function canOpenGuardians(viewer: Viewer): boolean {
  if (isGuardian(viewer) || !can(viewer, "GET /api/guardians")) return false;
  return viewer.role !== "STAFF" || viewer.permissions.includes("ENROLLMENT") || viewer.permissions.includes("TRANSPORT");
}
