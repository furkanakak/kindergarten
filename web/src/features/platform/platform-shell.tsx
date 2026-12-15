"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { createContext, use, useContext, useState, type ReactNode } from "react";
import { browser } from "react-dom";
import type { Endpoint } from "@/api/access.generated";
import type { PlatformUserDto } from "@/api/schema";
import { canPlatform } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { platformLogout } from "@/lib/api/session";
import { platformRoleLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { ErrorNotice, Loading } from "@/components/ui/feedback";
import { Icon, type IconName } from "@/components/ui/icon";
import { ThemeControl } from "@/features/landing/theme-control";
import { PlatformRoot } from "./platform-root";

/** Platform ekibinin tarihleri (deneme bitişi, ödeme dönemi) bu saat diliminde gösterilir; sunucu da aynısını kullanır. */
export const PLATFORM_TIME_ZONE = "Europe/Istanbul";

interface PlatformSession {
  user: PlatformUserDto;
  /** Bu kullanıcının rolü uç noktayı çağırabilir mi? (sözleşmeden üretilen tablo) */
  can: (endpoint: Endpoint) => boolean;
}

const PlatformSessionContext = createContext<PlatformSession | null>(null);

export { formatBytes } from "@/lib/format";

export function usePlatformSession(): PlatformSession {
  const session = useContext(PlatformSessionContext);
  if (!session) throw new Error("usePlatformSession yalnızca PlatformShell içinde kullanılabilir");
  return session;
}

const navigation: { href: string; label: string; icon: IconName; endpoint: Endpoint }[] = [
  { href: "/platform", label: "Kurumlar", icon: "home", endpoint: "GET /api/platform/organizations" },
  { href: "/platform/paketler", label: "Paketler", icon: "star", endpoint: "GET /api/platform/plans" },
  { href: "/platform/mesajlar", label: "Mesajlar", icon: "send", endpoint: "GET /api/platform/threads" },
  { href: "/platform/odemeler", label: "Ödemeler", icon: "fee", endpoint: "GET /api/platform/payments" },
  { href: "/platform/talepler", label: "Talepler / İletişim", icon: "form", endpoint: "GET /api/platform/contact-requests" },
  { href: "/platform/metinler", label: "Diller ve metinler", icon: "msg", endpoint: "GET /api/platform/languages" },
  { href: "/platform/kayit", label: "Değişiklik kaydı", icon: "clock", endpoint: "GET /api/platform/audit" },
  { href: "/platform/silme-kayitlari", label: "Silme kayıtları", icon: "trash", endpoint: "GET /api/platform/deletions" },
];

/**
 * Platform Yönetimi çerçevesi: bizim ekibin paneli. Kurumların ticari durumu, paketler, kullanım sayıları,
 * destek işleri, kurum yöneticileriyle mesajlaşma ve ödeme takibi. Çocuk, veli, fotoğraf, rapor, sağlık ya da kurum
 * içi mesaj verisi burada yoktur; sunucu da platform oturumuna bu verileri vermez.
 */
export function PlatformShell({ children }: { children: ReactNode }) {
  use(browser("Platform oturumu httpOnly çerezde; kullanıcı bilgisi tarayıcıda /bff üzerinden yüklenir."));
  const me = useQuery({ queryKey: ["platform-me"], queryFn: () => unwrap(api.GET("/api/platform/me")) });
  const pathname = usePathname();

  if (me.isPending)
    return (
      <PlatformRoot>
        <Loading label="Platform Yönetimi açılıyor…" />
      </PlatformRoot>
    );
  if (me.isError) {
    return (
      <PlatformRoot>
        <main className="sb-main nonav">
          <ErrorNotice error={me.error} onRetry={() => me.refetch()} />
        </main>
      </PlatformRoot>
    );
  }
  const user = me.data;
  const session: PlatformSession = { user, can: (endpoint) => canPlatform(user.role, endpoint) };
  const items = navigation.filter((n) => session.can(n.endpoint));
  const isActive = (href: string) => (href === "/platform" ? pathname === href || pathname.startsWith("/platform/kurumlar") : pathname.startsWith(href));

  return (
    <PlatformSessionContext.Provider value={session}>
      <PlatformRoot>
        <div className="sb-shell">
          {/* Geniş ekran: soldaki cam ray (uygulamadaki .sb-rail ile aynı). */}
          <nav aria-label="Platform menüsü" className="sb-rail">
            <Link href="/platform" className="sb-rail-org" style={{ color: "inherit", textDecoration: "none" }}>
              Platform Yönetimi
            </Link>
            <ul>
              {items.map((item) => (
                <li key={item.href}>
                  <Link href={item.href} aria-current={isActive(item.href) ? "page" : undefined} className={`sb-ri${isActive(item.href) ? " on" : ""}`}>
                    <Icon name={item.icon} />
                    <span>{item.label}</span>
                  </Link>
                </li>
              ))}
            </ul>
            <UserCard user={user} fill />
          </nav>
          <main className="sb-main">
            {/* Dar ekran: üstte ince şerit ve kaydırılabilir menü çipleri. */}
            <div className="grid gap-[14px] min-[900px]:hidden">
              <div className="row between sb-strip">
                <Link href="/platform" className="sb-org" style={{ color: "inherit", textDecoration: "none" }}>
                  Platform Yönetimi
                </Link>
                <UserCard user={user} />
              </div>
              <nav aria-label="Platform menüsü" className="chips">
                {items.map((item) => (
                  <Link key={item.href} href={item.href} aria-current={isActive(item.href) ? "page" : undefined} className={`chip${isActive(item.href) ? " on" : ""}`} style={{ color: isActive(item.href) ? undefined : "inherit", textDecoration: "none" }}>
                    <Icon name={item.icon} size={18} />
                    {item.label}
                  </Link>
                ))}
              </nav>
            </div>
            {children}
          </main>
        </div>
      </PlatformRoot>
    </PlatformSessionContext.Provider>
  );
}

/** Oturumdaki platform çalışanı, tema seçimi (Sistem / Açık / Koyu; tanıtım sitesiyle ortak tercih) ve çıkış. */
function UserCard({ user, fill }: { user: PlatformUserDto; fill?: boolean }) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const [busy, setBusy] = useState(false);
  const signOut = async () => {
    setBusy(true);
    try {
      await platformLogout();
    } finally {
      queryClient.clear();
      router.replace("/platform/giris");
    }
  };
  return (
    <div className={fill ? "grid gap-2" : "row"}>
      <span className={fill ? "tile-tx" : "tile-tx hidden sm:grid"} style={{ padding: fill ? "0 6px" : undefined }}>
        <b>{user.displayName}</b>
        <small>{platformRoleLabel[user.role]}</small>
      </span>
      <ThemeControl base="sb-theme" className={fill ? "" : "sb-theme-c"} />
      <Button variant="neutral" size={fill ? "md" : "sm"} fill={fill} icon="out" busy={busy} onClick={signOut}>
        Çıkış
      </Button>
    </div>
  );
}
