/**
 * Oturum çerezlerinin adları. Hem proxy.ts (yönlendirme) hem de sunucu oturum kodu kullanır.
 * Kurum (Veli Uygulaması + Kurum Paneli) ve Platform Yönetimi oturumları ayrı çerezdedir: biri diğerinin
 * yerine kullanılamaz, sunucu da birinin token'ını diğerinin uç noktalarında reddeder.
 */
export const SESSION_COOKIE = "kres_session";
export const PLATFORM_SESSION_COOKIE = "kres_platform_session";

export type SessionRealm = "organization" | "platform";

export function cookieFor(realm: SessionRealm): string {
  return realm === "platform" ? PLATFORM_SESSION_COOKIE : SESSION_COOKIE;
}
