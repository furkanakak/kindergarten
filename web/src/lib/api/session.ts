import type { LoginRequest, RedeemInviteRequest, UserDto } from "@/api/schema";
import { ApiError } from "./client";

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

export function logout() {
  return postSession<{ ok: boolean }>("/session/logout");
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
