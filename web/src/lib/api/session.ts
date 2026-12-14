import type { CompletePasswordRequest, LoginRequest, PlatformUserDto, RedeemInviteRequest, UserDto } from "@/api/schema";
import type { QueryClient } from "@tanstack/react-query";
import { api, ApiError, unwrap } from "./client";

/**
 * Oturum açma/kapama. Bunlar Ktor'a değil Next.js'in /session uç noktalarına gider;
 * orada token httpOnly çereze yazılır ya da silinir.
 */
export function login(body: LoginRequest) {
  return postSession<{ user: UserDto }>("/session/login", body);
}

export function redeemInvite(body: RedeemInviteRequest) {
  return postSession<{ user: UserDto }>("/session/redeem", body);
}

/** Aynı oturumda başka bir kuruma (bağlama) geçer; çerezdeki token yenisiyle değişir. */
export function switchContext(membershipId: string) {
  return postSession<{ user: UserDto }>("/session/context", { membershipId });
}

let moving: Promise<boolean> | null = null;

/** Geçiş yapılamadı: oturum sunucuda da kapatılır, önbellek boşaltılır (giriş ekranına dönülür). */
async function leave(queryClient: QueryClient) {
  await logout().catch(() => undefined);
  queryClient.clear();
}

/**
 * Bulunulan kurumdaki erişim kapandı: hesabın en son kullanılan açık kurumuna geçilir ve önbellek boşaltılır.
 * Aynı anda düşen birden çok istek tek geçiş yapar. Açık kurum yoksa false (giriş ekranına dönülür).
 */
export function moveToOpenContext(queryClient: QueryClient): Promise<boolean> {
  moving ??= (async () => {
    try {
      const contexts = await unwrap(api.GET("/api/me/contexts"));
      const next = contexts[0];
      if (!next) {
        await leave(queryClient);
        return false;
      }
      await switchContext(next.membershipId);
      // Önceki kurumun verisi atılır; açık sorgular yeni kurumla yeniden yüklenir.
      void queryClient.resetQueries();
      return true;
    } catch {
      await leave(queryClient);
      return false;
    } finally {
      moving = null;
    }
  })();
  return moving;
}

/** Çıkış: oturum sunucuda da kapatılır. */
export function logout() {
  return postSession<{ ok: boolean }>("/session/logout");
}

/** Şifre belirleme / sıfırlama linkiyle yeni şifre; başarılıysa oturum açılır. */
export function completePassword(body: CompletePasswordRequest) {
  return postSession<{ user: UserDto }>("/session/password", body);
}

export function platformLogin(body: LoginRequest) {
  return postSession<{ user: PlatformUserDto }>("/session/platform/login", body);
}

export function platformLogout() {
  return postSession<{ ok: boolean }>("/session/platform/logout");
}

async function postSession<T>(path: string, body?: unknown): Promise<T> {
  let response: Response;
  try {
    response = await fetch(path, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new ApiError(0, "network", "İnternet bağlantınızı kontrol edip yeniden deneyin.");
  }
  const payload = await response.json().catch(() => null);
  if (!response.ok) {
    throw new ApiError(response.status, payload?.code ?? "unknown", payload?.message ?? "Beklenmeyen bir hata oluştu.");
  }
  return payload as T;
}
