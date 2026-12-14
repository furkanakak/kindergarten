import "server-only";
import { NextResponse, type NextRequest } from "next/server";
import type { SessionRealm } from "@/lib/session-cookie";
import { backendUnreachable, callBackend } from "./backend";
import { clearSessionCookie, isSameOrigin, readSessionToken, writeSessionCookie } from "./session";

/** Ktor'un oturum açan uç noktaları. Hepsi `{ token, expiresAt, user }` döner. */
const AUTH_PATHS = {
  "/api/auth/login": "organization",
  "/api/auth/invites/redeem": "organization",
  "/api/auth/password-tokens/complete": "organization",
  "/api/auth/context": "organization",
  "/api/auth/invites/accept": "organization",
  "/api/platform/auth/login": "platform",
} as const satisfies Record<string, SessionRealm>;

export type AuthPath = keyof typeof AUTH_PATHS;

/** Açık oturumla çağrılanlar (bağlam değiştirme, girişli hesapla davet kabulü): mevcut token iletilir, yenisi yazılır. */
const NEEDS_SESSION: ReadonlySet<AuthPath> = new Set(["/api/auth/context", "/api/auth/invites/accept"]);

/** Bu yollar /bff vekilinden çağrılamaz: token çereze yalnızca /session uç noktalarında yazılır. */
export const authPaths: readonly string[] = Object.keys(AUTH_PATHS);

function forbiddenOrigin() {
  return NextResponse.json({ code: "forbidden", message: "Geçersiz istek kaynağı" }, { status: 403 });
}

/**
 * Giriş, davetle kayıt, şifre belirleme: isteği Ktor'a iletir, dönen token'ı httpOnly çereze yazar.
 * Token tarayıcıya hiç verilmez; yanıtta yalnızca kullanıcı bilgisi döner.
 */
export function authenticateVia(backendPath: AuthPath) {
  const realm = AUTH_PATHS[backendPath];
  return async function POST(request: NextRequest) {
    if (!isSameOrigin(request)) return forbiddenOrigin();
    const headers: Record<string, string> = { "Content-Type": "application/json" };
    if (NEEDS_SESSION.has(backendPath)) {
      const current = readSessionToken(request, realm);
      if (!current) return NextResponse.json({ code: "unauthorized", message: "Oturum bulunamadı" }, { status: 401 });
      headers.Authorization = `Bearer ${current}`;
    }
    const upstream = await callBackend(backendPath, { method: "POST", headers, body: await request.text() }, request);
    if (!upstream) return backendUnreachable();
    if (!upstream.ok) return passThrough(upstream);

    const auth = (await upstream.json()) as { token: string; expiresAt: string; user: unknown };
    const response = NextResponse.json({ user: auth.user });
    writeSessionCookie(response, auth.token, auth.expiresAt, realm);
    return response;
  };
}

/**
 * Çıkış: önce oturum Ktor'da kapatılır (token o anda geçersiz olur), sonra çerez silinir.
 * Sunucuya ulaşılamasa da çerez silinir; kullanıcı çıkmış sayılır.
 */
export function signOutVia(realm: SessionRealm) {
  const backendPath = realm === "platform" ? "/api/platform/auth/logout" : "/api/auth/logout";
  return async function POST(request: NextRequest) {
    if (!isSameOrigin(request)) return forbiddenOrigin();
    const token = readSessionToken(request, realm);
    if (token) {
      await callBackend(backendPath, {
        method: "POST",
        headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
        body: "{}",
      });
    }
    const response = NextResponse.json({ ok: true });
    clearSessionCookie(response, realm);
    return response;
  };
}

/** Ktor yanıtını durum kodu ve gövdesiyle aynen döndürür. */
export async function passThrough(upstream: Response): Promise<Response> {
  const headers = new Headers();
  const contentType = upstream.headers.get("content-type");
  if (contentType) headers.set("content-type", contentType);
  // 429 yanıtında istemci ne kadar beklemesi gerektiğini bilsin.
  const retryAfter = upstream.headers.get("retry-after");
  if (retryAfter) headers.set("retry-after", retryAfter);
  return new Response(upstream.body, { status: upstream.status, headers });
}
