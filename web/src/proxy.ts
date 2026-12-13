import { NextResponse, type NextRequest } from "next/server";
import { SESSION_COOKIE } from "@/lib/session-cookie";

/**
 * Yalnızca yönlendirme: oturum çerezi yoksa girişe, varsa giriş ekranından ana sayfaya.
 * Çerezin geçerliliğini burada denetlemeyiz; geçersizse API 401 döner ve istemci girişe gider.
 */
const PUBLIC_PATHS = ["/giris", "/davet"];

export function proxy(request: NextRequest) {
  const { pathname, search } = request.nextUrl;
  const hasSession = request.cookies.has(SESSION_COOKIE);
  const isPublic = PUBLIC_PATHS.some((p) => pathname === p || pathname.startsWith(`${p}/`));

  if (!hasSession && !isPublic) {
    const login = new URL("/giris", request.url);
    if (pathname !== "/") login.searchParams.set("donus", `${pathname}${search}`);
    return NextResponse.redirect(login);
  }
  if (hasSession && pathname === "/giris") {
    return NextResponse.redirect(new URL("/", request.url));
  }
  return NextResponse.next();
}

export const config = {
  matcher: ["/((?!bff|session|_next/static|_next/image|favicon.ico|.*\\.(?:svg|png|jpg|ico)$).*)"],
};
