import "server-only";
import type { NextRequest, NextResponse } from "next/server";
import { cookieFor, type SessionRealm } from "@/lib/session-cookie";
import { secureCookies } from "./config";

/**
 * Oturum: Ktor'un verdiği JWT tarayıcıda JavaScript'in okuyamadığı (httpOnly) bir çerezde durur.
 * Tarayıcı API'ye doğrudan değil /bff vekili üzerinden gider; vekil çerezi Authorization başlığına çevirir.
 */
export function readSessionToken(request: NextRequest, realm: SessionRealm = "organization"): string | undefined {
  return request.cookies.get(cookieFor(realm))?.value;
}

export function writeSessionCookie(response: NextResponse, token: string, expiresAt: string, realm: SessionRealm = "organization") {
  response.cookies.set(cookieFor(realm), token, {
    httpOnly: true,
    secure: secureCookies,
    sameSite: "lax",
    path: "/",
    expires: new Date(expiresAt),
  });
}

export function clearSessionCookie(response: NextResponse, realm: SessionRealm = "organization") {
  response.cookies.set(cookieFor(realm), "", { httpOnly: true, secure: secureCookies, sameSite: "lax", path: "/", maxAge: 0 });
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
