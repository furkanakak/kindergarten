import "server-only";
import type { NextRequest, NextResponse } from "next/server";
import { SESSION_COOKIE } from "@/lib/session-cookie";
import { secureCookies } from "./config";

/**
 * Oturum: Ktor'un verdiği JWT tarayıcıda JavaScript'in okuyamadığı (httpOnly) bir çerezde durur.
 * Tarayıcı API'ye doğrudan değil /bff vekili üzerinden gider; vekil çerezi Authorization başlığına çevirir.
 */
export function readSessionToken(request: NextRequest): string | undefined {
  return request.cookies.get(SESSION_COOKIE)?.value;
}

export function writeSessionCookie(response: NextResponse, token: string, expiresAt: string) {
  response.cookies.set(SESSION_COOKIE, token, {
    httpOnly: true,
    secure: secureCookies,
    sameSite: "lax",
    path: "/",
    expires: new Date(expiresAt),
  });
}

export function clearSessionCookie(response: NextResponse) {
  response.cookies.set(SESSION_COOKIE, "", { httpOnly: true, secure: secureCookies, sameSite: "lax", path: "/", maxAge: 0 });
}

/**
 * Çerezle çalışan uç noktalarda başka sitelerden gelen değiştirici istekleri reddeder (CSRF).
 * SameSite=Lax çoğunu zaten engeller; bu ikinci bir kilit.
 */
export function isSameOrigin(request: NextRequest): boolean {
  const origin = request.headers.get("origin");
  if (!origin) return request.method === "GET" || request.method === "HEAD";
  return origin === request.nextUrl.origin;
}
