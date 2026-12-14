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

/** Platform ekibinin tarihleri (deneme bitişi, fatura vadesi) bu saat diliminde gösterilir; sunucu da aynısını kullanır. */
export const PLATFORM_TIME_ZONE = "Europe/Istanbul";

interface PlatformSession {
  user: PlatformUserDto;
  /** Bu kullanıcının rolü uç noktayı çağırabilir mi? (sözleşmeden üretilen tablo) */
  can: (endpoint: Endpoint) => boolean;
}

const PlatformSessionContext = createContext<PlatformSession | null>(null);

export function usePlatformSession(): PlatformSession {
  const session = useContext(PlatformSessionContext);
  if (!session) throw new Error("usePlatformSession yalnızca PlatformShell içinde kullanılabilir");
  return session;
}

const navigation: { href: string; label: string; endpoint: Endpoint }[] = [
  { href: "/platform", label: "Kurumlar", endpoint: "GET /api/platform/organizations" },
  { href: "/platform/paketler", label: "Paketler", endpoint: "GET /api/platform/plans" },
  { href: "/platform/duyurular", label: "Duyurular", endpoint: "GET /api/platform/announcements" },
  { href: "/platform/faturalar", label: "Faturalar", endpoint: "GET /api/platform/invoices" },
  { href: "/platform/kayit", label: "Değişiklik kaydı", endpoint: "GET /api/platform/audit" },
];

/**
 * Platform Yönetimi çerçevesi: bizim ekibin paneli. Kurumların ticari durumu, paketler, kullanım sayıları,
 * destek işleri ve faturalar. Çocuk, veli, fotoğraf, rapor, sağlık ya da mesaj verisi burada yoktur; sunucu da
 * platform oturumuna bu verileri vermez.
 */
export function PlatformShell({ children }: { children: ReactNode }) {
  use(browser("Platform oturumu httpOnly çerezde; kullanıcı bilgisi tarayıcıda /bff üzerinden yüklenir."));
  const me = useQuery({ queryKey: ["platform-me"], queryFn: () => unwrap(api.GET("/api/platform/me")) });
  const pathname = usePathname();

  if (me.isPending) return <Loading label="Platform Yönetimi açılıyor…" />;
  if (me.isError) {
    return (
      <main className="mx-auto max-w-lg p-6">
        <ErrorNotice error={me.error} onRetry={() => me.refetch()} />
      </main>
    );
  }
  const user = me.data;
  const session: PlatformSession = { user, can: (endpoint) => canPlatform(user.role, endpoint) };
  const items = navigation.filter((n) => session.can(n.endpoint));
  const isActive = (href: string) => (href === "/platform" ? pathname === href || pathname.startsWith("/platform/kurumlar") : pathname.startsWith(href));

  return (
    <PlatformSessionContext.Provider value={session}>
      <div className="flex min-h-screen flex-col bg-stone-50">
        <TopBar user={user} />
        <div className="mx-auto flex w-full max-w-7xl flex-1 flex-col md:flex-row">
          <nav aria-label="Platform menüsü" className="border-b border-stone-200 bg-white md:w-56 md:shrink-0 md:border-r md:border-b-0">
            <ul className="flex gap-1 overflow-x-auto p-2 md:flex-col">
              {items.map((item) => (
                <li key={item.href} className="shrink-0">
                  <Link
                    href={item.href}
                    aria-current={isActive(item.href) ? "page" : undefined}
                    className={`block rounded-lg px-3 py-2 text-sm whitespace-nowrap ${
                      isActive(item.href) ? "bg-stone-900 font-semibold text-white" : "text-stone-700 hover:bg-stone-100"
                    }`}
                  >
                    {item.label}
                  </Link>
                </li>
              ))}
            </ul>
          </nav>
          <main className="min-w-0 flex-1 p-4 sm:p-6">{children}</main>
        </div>
      </div>
    </PlatformSessionContext.Provider>
  );
}

function TopBar({ user }: { user: PlatformUserDto }) {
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
    <header className="sticky top-0 z-20 flex items-center justify-between gap-3 bg-stone-900 px-4 py-3 text-white shadow">
      <Link href="/platform" className="font-semibold">
        Platform Yönetimi
      </Link>
      <div className="flex items-center gap-3 text-sm">
        <span className="hidden sm:inline">
          {user.displayName} <span className="opacity-75">· {platformRoleLabel[user.role]}</span>
        </span>
        <Button variant="secondary" size="sm" busy={busy} onClick={signOut}>
          Çıkış
        </Button>
      </div>
    </header>
  );
}

/** Bayt → "1,2 GB" */
export function formatBytes(bytes: number): string {
  const units = ["B", "KB", "MB", "GB", "TB"];
  let value = bytes;
  let unit = 0;
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024;
    unit++;
  }
  return `${new Intl.NumberFormat("tr-TR", { maximumFractionDigits: unit === 0 ? 0 : 1 }).format(value)} ${units[unit]}`;
}
