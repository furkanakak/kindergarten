import { NextResponse, type NextRequest } from "next/server";
import { clearSessionCookie, isSameOrigin } from "@/server/session";

/**
 * Çıkış: çerezi siler. Sözleşmede sunucu tarafında token'ı iptal eden bir uç nokta yok;
 * token süresi dolana kadar teknik olarak geçerli kalır (bkz. web/README.md, açık konular).
 */
export function POST(request: NextRequest) {
  if (!isSameOrigin(request)) {
    return NextResponse.json({ code: "forbidden", message: "Geçersiz istek kaynağı" }, { status: 403 });
  }
  const response = NextResponse.json({ ok: true });
  clearSessionCookie(response);
  return response;
}
