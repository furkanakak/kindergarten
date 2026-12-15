import { NextRequest } from "next/server";
import { describe, expect, it } from "vitest";
import { PLATFORM_SESSION_COOKIE, SESSION_COOKIE } from "@/lib/session-cookie";
import { navLinks } from "@/features/landing/content";
import { LANDING_PATHS, config, proxy } from "./proxy";

function visit(path: string, cookie?: string) {
  const request = new NextRequest(`http://localhost${path}`);
  if (cookie) request.cookies.set(cookie, "token");
  return proxy(request);
}

describe("proxy", () => {
  it("tanıtım sitesi oturumsuz açılır, girişe yönlenmez", () => {
    for (const path of ["/", "/ozellikler", "/ekranlar", "/blog", "/blog/kreste-teslim-guvenligi", "/sss", "/iletisim", "/yasal", "/sitemap.xml", "/robots.txt", "/ekranlar/veli-gunluk-rapor.webp"]) {
      const response = visit(path);
      expect(response.headers.get("location"), path).toBeNull();
    }
  });

  it("oturum çerezi olsa da tanıtım sitesi olduğu gibi açılır", () => {
    expect(visit("/", SESSION_COOKIE).headers.get("location")).toBeNull();
    expect(visit("/", PLATFORM_SESSION_COOKIE).headers.get("location")).toBeNull();
    expect(visit("/blog", SESSION_COOKIE).headers.get("location")).toBeNull();
    expect(visit("/iletisim", PLATFORM_SESSION_COOKIE).headers.get("location")).toBeNull();
  });

  it("menüdeki her sayfa oturumsuz açılan adreslerdedir", () => {
    for (const link of navLinks) expect(LANDING_PATHS, link.href).toContain(link.href);
  });

  it("görüntü dosyaları (webp dahil) ara katmana hiç girmez", () => {
    const pattern = new RegExp(`^${config.matcher[0]}$`);
    expect(pattern.test("/ekranlar/veli-gunluk-rapor.webp")).toBe(false);
    expect(pattern.test("/ekranlar/masaustu.png")).toBe(false);
    expect(pattern.test("/ozellikler")).toBe(true);
  });

  it("benzer adla başlayan uygulama adresleri tanıtım sayfası sayılmaz", () => {
    expect(new URL(visit("/blogger").headers.get("location")!).pathname).toBe("/giris");
  });

  it("Platform Yönetimi oturumsuz girişe yönlenir, Talepler sayfası dahil", () => {
    const response = visit("/platform/talepler");
    expect(new URL(response.headers.get("location")!).pathname).toBe("/platform/giris");
    expect(visit("/platform/talepler", PLATFORM_SESSION_COOKIE).headers.get("location")).toBeNull();
  });
});
