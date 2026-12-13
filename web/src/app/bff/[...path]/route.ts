import { NextResponse, type NextRequest } from "next/server";
import { passThrough } from "@/server/auth-handler";
import { backendUnreachable, callBackend } from "@/server/backend";
import { clearSessionCookie, isSameOrigin, readSessionToken } from "@/server/session";

/**
 * Tarayıcıdan Ktor API'sine vekil: /bff/api/... → {API_BASE_URL}/api/...
 * Oturum çerezindeki token'ı Authorization başlığına çevirir. Yalnızca /api altını iletir.
 * Giriş ve kayıt bu vekilden değil /session uç noktalarından yapılır (token çereze orada yazılır).
 */
const BLOCKED = new Set(["api/auth/login", "api/auth/invites/redeem"]);

async function forward(request: NextRequest, ctx: RouteContext<"/bff/[...path]">) {
  const { path } = await ctx.params;
  const target = path.map(encodeURIComponent).join("/");
  if (path[0] !== "api" || BLOCKED.has(target)) {
    return NextResponse.json({ code: "not_found", message: "Bulunamadı" }, { status: 404 });
  }
  if (!isSameOrigin(request)) {
    return NextResponse.json({ code: "forbidden", message: "Geçersiz istek kaynağı" }, { status: 403 });
  }

  const headers = new Headers({ Accept: "application/json" });
  const token = readSessionToken(request);
  if (token) headers.set("Authorization", `Bearer ${token}`);
  const hasBody = request.method !== "GET" && request.method !== "HEAD";
  if (hasBody) headers.set("Content-Type", request.headers.get("content-type") ?? "application/json");

  const upstream = await callBackend(`/${target}${request.nextUrl.search}`, {
    method: request.method,
    headers,
    body: hasBody ? await request.text() : undefined,
  });
  if (!upstream) return backendUnreachable();

  const response = await passThrough(upstream);
  if (upstream.status === 401 && token) {
    // Süresi dolmuş ya da kullanıcı pasifleştirilmiş: çerezi temizle, proxy girişe yönlendirsin.
    const cleared = new NextResponse(response.body, { status: 401, headers: response.headers });
    clearSessionCookie(cleared);
    return cleared;
  }
  return response;
}

export { forward as GET, forward as POST, forward as PUT, forward as DELETE };
