import { NextResponse, type NextRequest } from "next/server";
import { PLATFORM_SESSION_COOKIE, SESSION_COOKIE } from "@/lib/session-cookie";

/**
 * Yalnızca yönlendirme: oturum çerezi yoksa girişe, varsa giriş ekranından ana sayfaya.
 *
 * Tanıtım sitesi ("/" ve LANDING_PATHS: menüdeki sayfalar, blog, yasal metinler, site haritası) herkese açıktır ve hiç
 * yönlendirilmez; iletişim formu /bff üzerinden gider
 * (aşağıdaki eşleştirici /bff'yi zaten dışarıda bırakır).
 * Çerezin geçerliliğini burada denetlemeyiz; geçersizse API 401 döner ve istemci girişe gider.
 *
 * İki alan vardır: /platform altı Platform Yönetimi (kendi çerezi ve girişi), geri kalanı Veli Uygulaması
 * ve Kurum Paneli.
 */
const PUBLIC_PATHS = ["/giris", "/davet", "/sifre", "/platform/giris"];

/**
 * Tanıtım sitesi: oturumla ilgisi yok, çerez olsa da olmasa da olduğu gibi açılır. Alt adresler de dahildir
 * (/blog/<yazı>, /ekranlar/<görüntü>.webp). Yeni bir tanıtım sayfası eklenince buraya da yazılır.
 */
export const LANDING_PATHS = ["/ozellikler", "/ekranlar", "/blog", "/sss", "/iletisim", "/yasal", "/sitemap.xml", "/robots.txt"];

function matches(pathname: string, prefix: string) {
  return pathname === prefix || pathname.startsWith(`${prefix}/`);
}

export function proxy(request: NextRequest) {
  const { pathname, search } = request.nextUrl;
  if (pathname === "/" || LANDING_PATHS.some((p) => matches(pathname, p))) return NextResponse.next();
  const isPlatform = matches(pathname, "/platform");
  const login = isPlatform ? "/platform/giris" : "/giris";
  const home = isPlatform ? "/platform" : "/";
  const hasSession = request.cookies.has(isPlatform ? PLATFORM_SESSION_COOKIE : SESSION_COOKIE);
  const isPublic = PUBLIC_PATHS.some((p) => matches(pathname, p) && (isPlatform || !p.startsWith("/platform")));

  if (!hasSession && !isPublic) {
    const target = new URL(login, request.url);
    if (pathname !== home) target.searchParams.set("donus", `${pathname}${search}`);
    return NextResponse.redirect(target);
  }
  if (hasSession && pathname === login) {
    return NextResponse.redirect(new URL(home, request.url));
  }
  return NextResponse.next();
}

export const config = {
  matcher: ["/((?!bff|session|_next/static|_next/image|favicon.ico|.*\\.(?:svg|png|jpg|webp|avif|ico)$).*)"],
};
