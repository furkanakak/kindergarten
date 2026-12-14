"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { use, useState, type ReactNode } from "react";
import { browser } from "react-dom";
import { ClosureScreen } from "@/features/closure/closure-screen";
import { ConsentDocuments } from "@/features/legal/consent-documents";
import { isRouteVisible, visibleNavigation } from "@/lib/navigation";
import { api, unwrap } from "@/lib/api/client";
import { logout, switchContext } from "@/lib/api/session";
import type { ContextDto } from "@/api/schema";
import { contextLabel } from "@/lib/contexts";
import { brandingStyle } from "@/lib/brand";
import { rememberBrandSlug } from "@/lib/brand-slug";
import { roleLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, Loading } from "@/components/ui/feedback";
import { RemoteImage } from "@/components/ui/remote-image";
import { SessionProvider, useSession } from "./session-context";

export const meQueryKey = ["me"] as const;

export function useMeQuery() {
  return useQuery({ queryKey: meQueryKey, queryFn: () => unwrap(api.GET("/api/me")) });
}

/**
 * Oturum açmış kullanıcının çerçevesi: kurum markası, menü ve KVKK kapısı. Yalnızca tarayıcıda çizilir
 * (bkz. (app)/layout.tsx); bu yüzden alt ekranlar sessionStorage gibi tarayıcı API'lerini rahatça kullanabilir.
 * KVKK onayı bekleniyorsa diğer ekranlar yerine onay ekranı gösterilir (sunucu da diğer
 * uç noktalara 403 consent_required döner). Kurum kapatıldıysa yönetici yalnızca verileri indirme ekranını görür.
 */
export function AppShell({ children }: { children: ReactNode }) {
  use(browser("Oturum httpOnly çerezde; kullanıcı bilgisi tarayıcıda /bff üzerinden yüklenir."));
  const me = useMeQuery();

  if (me.isPending) return <Loading label="Hesabınız açılıyor…" />;
  if (me.isError) {
    return (
      <main className="mx-auto max-w-lg p-6">
        <ErrorNotice error={me.error} onRetry={() => me.refetch()} />
      </main>
    );
  }

  const { organization, user } = me.data;
  rememberBrandSlug(organization.branding.slug);
  return (
    <SessionProvider me={me.data}>
      <div style={brandingStyle(organization.branding)} className="brand-scope flex min-h-screen flex-col bg-brand-bg text-brand-ink">
        <TopBar title={organization.branding.displayName} logoUrl={organization.branding.logoUrl} userName={user.displayName} role={roleLabel[user.role]}>
          {(me.data.contexts?.length ?? 0) > 1 && <ContextSwitcher contexts={me.data.contexts ?? []} />}
        </TopBar>
        {me.data.closure ? (
          <main className="mx-auto w-full max-w-3xl flex-1 p-4 sm:p-6">
            <ClosureScreen closure={me.data.closure} timeZone={organization.timezone} />
          </main>
        ) : me.data.consentRequired ? (
          <main className="mx-auto w-full max-w-3xl flex-1 p-4 sm:p-6">
            <ConsentDocuments mode="gate" />
          </main>
        ) : (
          <Frame unread={me.data.unreadNotifications}>{children}</Frame>
        )}
      </div>
    </SessionProvider>
  );
}

/**
 * Aynı hesabın kurumları (bağlamları) arasında geçiş: birden çok kurumda çalışan personel ya da başka kurumda
 * çocuğu olan veli için. Geçişte yeni token çereze yazılır, önceki kurumun tüm verisi bellekten atılır ve
 * ana sayfaya dönülür; tema yeni kurumun renklerine kısa bir geçişle döner.
 */
export function ContextSwitcher({ contexts }: { contexts: ContextDto[] }) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const current = contexts.find((c) => c.current);
  const onChange = async (membershipId: string) => {
    if (membershipId === current?.membershipId) return;
    setBusy(true);
    setError(null);
    try {
      await switchContext(membershipId);
      // Önceki kurumun verisi bir an bile görünmesin: önce önbellek boşaltılır (açık sorgular yeni kurumla yeniden
      // yüklenir), sonra ana sayfaya gidilir.
      const reloaded = queryClient.resetQueries();
      router.replace("/");
      await reloaded;
    } catch (e) {
      setError(e instanceof Error ? e.message : "Kurum değiştirilemedi.");
    } finally {
      setBusy(false);
    }
  };
  return (
    <label className="flex items-center gap-2 text-sm">
      <span className="sr-only">Kurum</span>
      <select
        value={current?.membershipId ?? ""}
        disabled={busy}
        onChange={(e) => onChange(e.target.value)}
        title={error ?? undefined}
        aria-invalid={error ? true : undefined}
        className="max-w-48 truncate rounded-full bg-white/85 px-3 py-1 font-semibold text-stone-800 shadow-sm sm:max-w-64"
      >
        {contexts.map((c) => (
          <option key={c.membershipId} value={c.membershipId}>
            {contextLabel(c)}
          </option>
        ))}
      </select>
      {error && <span role="alert" className="sr-only">{error}</span>}
    </label>
  );
}

function TopBar({ title, logoUrl, userName, role, children }: { title: string; logoUrl?: string | null; userName: string; role: string; children?: ReactNode }) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const [busy, setBusy] = useState(false);
  const signOut = async () => {
    setBusy(true);
    try {
      await logout();
    } finally {
      // Önceki kullanıcının verisi bellekte kalmasın.
      queryClient.clear();
      router.replace("/giris");
    }
  };
  return (
    <header className="cloud-band sticky top-0 z-20 flex items-center justify-between gap-3 rounded-b-[34px] px-5 py-4 text-stone-900 shadow-[var(--shadow-soft)]">
      <Link href="/" className="flex min-w-0 items-center gap-2 font-heading text-xl font-extrabold">
        {logoUrl && <RemoteImage src={logoUrl} alt="" className="size-9 rounded-xl bg-white object-contain p-0.5" />}
        <span className="truncate">{title}</span>
      </Link>
      <div className="flex items-center gap-3 text-sm">
        {children}
        <span className="hidden sm:inline">
          {userName} <span className="opacity-75">· {role}</span>
        </span>
        <Button variant="secondary" size="sm" busy={busy} onClick={signOut}>
          Çıkış
        </Button>
      </div>
    </header>
  );
}

function Frame({ unread, children }: { unread: number; children: ReactNode }) {
  const pathname = usePathname();
  const { viewer } = useSession();
  const items = visibleNavigation(viewer);
  const isActive = (href: string) => (href === "/" ? pathname === "/" : pathname === href || pathname.startsWith(`${href}/`));

  return (
    <div className="mx-auto flex w-full max-w-7xl flex-1 flex-col md:flex-row">
      {/* Telefonda altta yüzen ince cam menü; geniş ekranda soldaki sütun. */}
      <nav
        aria-label="Ana menü"
        className="glass fixed inset-x-4 bottom-3 z-30 rounded-[26px] md:static md:w-60 md:shrink-0 md:self-start md:mt-4 md:ml-2"
      >
        <ul className="flex gap-1 overflow-x-auto p-1.5 md:flex-col md:overflow-visible md:p-2">
          {items.map((item) => (
            <li key={item.href} className="shrink-0">
              <Link
                href={item.href}
                aria-current={isActive(item.href) ? "page" : undefined}
                className={`flex items-center justify-between gap-2 rounded-full px-4 py-2 text-sm font-semibold whitespace-nowrap transition ${
                  isActive(item.href) ? "glass-pick" : "text-stone-700 hover:bg-white/70"
                }`}
              >
                {item.label}
                {item.href === "/bildirimler" && unread > 0 && (
                  <span
                    className="rounded-full bg-brand px-1.5 text-xs text-brand-contrast"
                    aria-label={`${unread} okunmamış`}
                  >
                    {unread}
                  </span>
                )}
              </Link>
            </li>
          ))}
        </ul>
      </nav>
      <main className="min-w-0 flex-1 p-4 pb-28 sm:p-6 sm:pb-28 md:pb-6">
        {isRouteVisible(pathname, viewer) ? children : <Empty>Bu ekran hesabınıza ya da kurumunuzda açık değil.</Empty>}
      </main>
    </div>
  );
}
