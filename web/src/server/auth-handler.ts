import "server-only";
import { NextResponse, type NextRequest } from "next/server";
import type { AuthResponse } from "@/api/schema";
import { backendUnreachable, callBackend } from "./backend";
import { isSameOrigin, writeSessionCookie } from "./session";

/**
 * Giriş ve davetle kayıt: isteği Ktor'a iletir, dönen token'ı httpOnly çereze yazar.
 * Token tarayıcıya hiç verilmez; yanıtta yalnızca kullanıcı bilgisi döner.
 */
export function authenticateVia(backendPath: "/api/auth/login" | "/api/auth/invites/redeem") {
  return async function POST(request: NextRequest) {
    if (!isSameOrigin(request)) {
      return NextResponse.json({ code: "forbidden", message: "Geçersiz istek kaynağı" }, { status: 403 });
    }
    const upstream = await callBackend(backendPath, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: await request.text(),
    });
    if (!upstream) return backendUnreachable();
    if (!upstream.ok) return passThrough(upstream);

    const auth = (await upstream.json()) as AuthResponse;
    const response = NextResponse.json({ user: auth.user });
    writeSessionCookie(response, auth.token, auth.expiresAt);
    return response;
  };
}

/** Ktor yanıtını durum kodu ve gövdesiyle aynen döndürür. */
export async function passThrough(upstream: Response): Promise<Response> {
  const headers = new Headers();
  const contentType = upstream.headers.get("content-type");
  if (contentType) headers.set("content-type", contentType);
  return new Response(upstream.body, { status: upstream.status, headers });
}
