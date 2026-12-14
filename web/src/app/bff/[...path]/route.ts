import { NextResponse, type NextRequest } from "next/server";
import type { SessionRealm } from "@/lib/session-cookie";
import { authPaths, passThrough } from "@/server/auth-handler";
import { backendUnreachable, callBackend } from "@/server/backend";
import { clearSessionCookie, isSameOrigin, readSessionToken } from "@/server/session";

/**
 * Tarayıcıdan Ktor API'sine vekil: /bff/api/... → {API_BASE_URL}/api/...
 * Oturum çerezindeki token'ı Authorization başlığına çevirir. Yalnızca /api altını iletir.
 * /api/platform/... Platform Yönetimi çerezini, geri kalanı kurum çerezini kullanır; biri diğerine hiç gönderilmez.
 * Oturum açan uç noktalar bu vekilden değil /session uç noktalarından çağrılır (token çereze orada yazılır).
 */
const BLOCKED = new Set(authPaths.map((p) => p.slice(1)));

async function forward(request: NextRequest, ctx: RouteContext<"/bff/[...path]">) {
  const { path } = await ctx.params;
  const target = path.map(encodeURIComponent).join("/");
  if (path[0] !== "api" || BLOCKED.has(target)) {
    return NextResponse.json({ code: "not_found", message: "Bulunamadı" }, { status: 404 });
  }
  if (!isSameOrigin(request)) {
    return NextResponse.json({ code: "forbidden", message: "Geçersiz istek kaynağı" }, { status: 403 });
  }

  const realm: SessionRealm = path[1] === "platform" ? "platform" : "organization";
  const headers = new Headers({ Accept: "application/json" });
  const token = readSessionToken(request, realm);
  if (token) headers.set("Authorization", `Bearer ${token}`);
  const hasBody = request.method !== "GET" && request.method !== "HEAD";
  if (hasBody) headers.set("Content-Type", request.headers.get("content-type") ?? "application/json");

  const upstream = await callBackend(`/${target}${request.nextUrl.search}`, {
    method: request.method,
    headers,
    body: hasBody ? await request.text() : undefined,
  }, request);
  if (!upstream) return backendUnreachable();
  if (!token) return passThrough(upstream);

  // Oturum sunucuda bittiyse (çıkış, şifre değişikliği, hesap kapatma) ya da kurum askıya alındıysa çerez de silinir.
  // "context_closed": bu kurumdaki erişim kapandı ama hesabın başka kurumu var; oturum (çerez) sürer, istemci geçiş yapar.
  const contextClosed = upstream.status === 401 && (await errorCode(upstream.clone())) === "context_closed";
  if (!contextClosed && (upstream.status === 401 || (upstream.status === 403 && realm === "organization" && (await isSuspended(upstream.clone()))))) {
    const response = await passThrough(upstream);
    const cleared = new NextResponse(response.body, { status: response.status, headers: response.headers });
    clearSessionCookie(cleared, realm);
    return cleared;
  }
  return passThrough(upstream);
}

async function errorCode(response: Response): Promise<string | undefined> {
  const body = await response.json().catch(() => null);
  return body?.code;
}

async function isSuspended(response: Response): Promise<boolean> {
  return (await errorCode(response)) === "organization_suspended";
}

export { forward as GET, forward as POST, forward as PUT, forward as DELETE };
