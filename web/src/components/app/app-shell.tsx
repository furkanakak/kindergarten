"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { use, useLayoutEffect, useRef, useState, type CSSProperties, type ReactNode } from "react";
import { browser } from "react-dom";
import { ClosureScreen } from "@/features/closure/closure-screen";
import { ConsentDocuments } from "@/features/legal/consent-documents";
import { barNavigation, isRouteVisible, visibleNavigation, type NavItem } from "@/lib/navigation";
import { api, unwrap } from "@/lib/api/client";
import { logout, switchContext } from "@/lib/api/session";
import type { ContextDto } from "@/api/schema";
import { contextLabel } from "@/lib/contexts";
import { brandingStyle } from "@/lib/brand";
import { rememberBrandSlug } from "@/lib/brand-slug";
import { roleLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, Loading } from "@/components/ui/feedback";
import { Icon, moduleColor } from "@/components/ui/icon";
import { RemoteImage } from "@/components/ui/remote-image";
import { Sheet } from "@/components/ui/sheet";
import { SekerBulutRoot } from "@/components/ui/root";
import { AddActionProvider, useAddActionClaimed } from "./add-action";
import { ProfilePhoto } from "./profile-photo";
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

  if (me.isPending)
    return (
      <SekerBulutRoot>
        <Loading label="Hesabınız açılıyor…" />
      </SekerBulutRoot>
    );
  if (me.isError) {
    return (
      <SekerBulutRoot>
        <main className="sb-main nonav">
          <ErrorNotice error={me.error} onRetry={() => me.refetch()} />
        </main>
      </SekerBulutRoot>
    );
  }

  const { organization } = me.data;
  rememberBrandSlug(organization.branding.slug);
  const gated = me.data.closure ? (
    <ClosureScreen closure={me.data.closure} timeZone={organization.timezone} />
  ) : me.data.consentRequired ? (
    <ConsentDocuments mode="gate" />
  ) : null;
  return (
    <SessionProvider me={me.data}>
      <SekerBulutRoot style={brandingStyle(organization.branding)}>
        {gated ? (
          <main className="sb-main nonav">
            <AccountStrip />
            {gated}
          </main>
        ) : (
          <AddActionProvider>
            <Frame unread={me.data.unreadNotifications}>{children}</Frame>
          </AddActionProvider>
        )}
      </SekerBulutRoot>
    </SessionProvider>
  );
}

/** KVKK ya da kapanış ekranında menü yoktur; kurum, hesap ve çıkış bu ince şeritte durur. */
function AccountStrip() {
  const { me } = useSession();
  return (
    <div className="row between sb-strip">
      <b className="sb-org">{me.organization.branding.displayName}</b>
      <div className="row">
        {(me.contexts?.length ?? 0) > 1 && <ContextSwitcher contexts={me.contexts ?? []} />}
        <SignOutButton />
      </div>
    </div>
  );
}

/**
 * Aynı hesabın kurumları (bağlamları) arasında geçiş: birden çok kurumda çalışan personel ya da başka kurumda
 * çocuğu olan veli için. Geçişte yeni token çereze yazılır, önceki kurumun tüm verisi bellekten atılır ve
 * ana sayfaya dönülür; tema yeni kurumun renklerine kısa bir geçişle döner.
 */
export function ContextSwitcher({ contexts, onSwitched }: { contexts: ContextDto[]; onSwitched?: () => void }) {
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
      onSwitched?.();
      await reloaded;
    } catch (e) {
      setError(e instanceof Error ? e.message : "Kurum değiştirilemedi.");
    } finally {
      setBusy(false);
    }
  };
  return (
    <div className="fld fix">
      <select
        id="sb-context"
        value={current?.membershipId ?? ""}
        disabled={busy}
        onChange={(e) => onChange(e.target.value)}
        aria-invalid={error ? true : undefined}
      >
        {contexts.map((c) => (
          <option key={c.membershipId} value={c.membershipId}>
            {contextLabel(c)}
          </option>
        ))}
      </select>
      <label htmlFor="sb-context">Kurum</label>
      {error && (
        <p className="err" role="alert" style={{ display: "flex" }}>
          {error}
        </p>
      )}
    </div>
  );
}

function SignOutButton({ fill }: { fill?: boolean }) {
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
    <Button variant="neutral" size={fill ? "md" : "sm"} fill={fill} icon="out" busy={busy} onClick={signOut}>
      Çıkış yap
    </Button>
  );
}

/** Hızlı işlemler (+): kullanıcının açabildiği oluşturma / kayıt ekranları, prototipin `.qbt` ızgarasında. */
const quickOrder = ["/mesajlar", "/duyurular", "/galeri", "/etkinlikler", "/yoklama", "/gunluk-rapor", "/ilaclar", "/anketler", "/aidat", "/asilar", "/teslim"];

function Frame({ unread, children }: { unread: number; children: ReactNode }) {
  const pathname = usePathname();
  const { viewer, me } = useSession();
  const items = visibleNavigation(viewer);
  const bar = barNavigation(viewer);
  const quick = quickOrder.map((h) => items.find((n) => n.href === h)).filter((n): n is NavItem => !!n).slice(0, 9);
  const [sheet, setSheet] = useState<"menu" | "quick" | null>(null);
  // Kendi ekleme düğmesi olan ekranda hızlı işlem düğmesi görünmez: bir ekranda iki "+" olmaz.
  const addClaimed = useAddActionClaimed();
  const showQuick = quick.length > 0 && !addClaimed;
  const isActive = (href: string) => (href === "/" ? pathname === "/" : pathname === href || pathname.startsWith(`${href}/`));
  const onBar = bar.some((n) => isActive(n.href));
  const close = () => setSheet(null);

  return (
    <div className="sb-shell">
      <Rail items={items} isActive={isActive} unread={unread} onQuick={showQuick ? () => setSheet("quick") : undefined} />
      <main className="sb-main">{isRouteVisible(pathname, viewer) ? children : <Empty>Bu ekran hesabınıza ya da kurumunuzda açık değil.</Empty>}</main>
      <BottomBar
        items={bar}
        isActive={isActive}
        menuActive={sheet === "menu" || !onBar}
        unread={unread}
        onMenu={() => setSheet("menu")}
        quickOpen={sheet === "quick"}
        onQuick={showQuick ? () => setSheet(sheet === "quick" ? null : "quick") : undefined}
      />
      <Sheet open={sheet === "quick"} onClose={close} title="Hızlı işlemler">
        <div className="grid3">
          {quick.map((n) => (
            <Link key={n.href} href={n.href} className="qbt" style={{ "--cx": moduleColor(n.icon) } as CSSProperties} onClick={close}>
              <span>
                <Icon name={n.icon} size={30} />
              </span>
              {n.label}
            </Link>
          ))}
        </div>
      </Sheet>
      <Sheet open={sheet === "menu"} onClose={close} title="Menü">
        <div className="row">
          {me.organization.branding.logoUrl ? (
            <RemoteImage src={me.organization.branding.logoUrl} alt="" className="sb-logo" />
          ) : (
            <span className="sb-avatar" aria-hidden>
              {me.user.displayName.slice(0, 1)}
            </span>
          )}
          <div className="tile-tx">
            <b>{me.user.displayName}</b>
            <small className="muted">
              {roleLabel[me.user.role]} · {me.organization.branding.displayName}
            </small>
          </div>
        </div>
        <ProfilePhoto />
        {(me.contexts?.length ?? 0) > 1 && <ContextSwitcher contexts={me.contexts ?? []} onSwitched={close} />}
        <div className="grid3">
          {items.map((n) => (
            <Link
              key={n.href}
              href={n.href}
              className="mod"
              style={{ "--cx": moduleColor(n.icon) } as CSSProperties}
              aria-current={isActive(n.href) ? "page" : undefined}
              onClick={close}
            >
              <Icon name={n.icon} size={34} />
              {n.label}
              {n.href === "/bildirimler" && unread > 0 && <span className="badge bad">{unread}</span>}
            </Link>
          ))}
        </div>
        <SignOutButton fill />
      </Sheet>
    </div>
  );
}

/**
 * Telefonda alttaki ince cam menü (`#sb-nav .nv`): dört ikon ve Menü; seçili ikonun arkasında içi boş cam küre
 * kayar ve yerine varınca esner. Üstünde sağda yuvarlak + düğmesi.
 */
function BottomBar({
  items,
  isActive,
  menuActive,
  unread,
  onMenu,
  quickOpen,
  onQuick,
}: {
  items: NavItem[];
  isActive: (href: string) => boolean;
  menuActive: boolean;
  unread: number;
  onMenu: () => void;
  quickOpen: boolean;
  onQuick?: () => void;
}) {
  const nv = useRef<HTMLDivElement>(null);
  const ind = useRef<HTMLSpanElement>(null);
  const activeKey = items.find((n) => isActive(n.href))?.href ?? (menuActive ? "menu" : "");
  useLayoutEffect(() => {
    const on = nv.current?.querySelector<HTMLElement>(".ni.on");
    const el = ind.current;
    if (!on || !el) return;
    const left = `${on.offsetLeft + on.offsetWidth / 2}px`;
    if (el.style.left && el.style.left !== left && !window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
      el.animate(
        [
          { transform: "scale(1)" },
          { transform: "scale(1.38,.74)", offset: 0.28 },
          { transform: "scale(.9,1.12)", offset: 0.58 },
          { transform: "scale(1.04,.97)", offset: 0.8 },
          { transform: "scale(1)" },
        ],
        { duration: 680, easing: "ease-out" },
      );
    }
    el.style.left = left;
  }, [activeKey]);
  return (
    <nav id="sb-nav" aria-label="Ana menü">
      <div className="nv" ref={nv}>
        <span className="nv-ind" ref={ind} />
        {items.map((n) => (
          <Link key={n.href} href={n.href} className={`ni${isActive(n.href) ? " on" : ""}`} aria-label={n.label} aria-current={isActive(n.href) ? "page" : undefined}>
            <span className="ni-ic">
              <Icon name={n.icon} />
              {n.href === "/bildirimler" && unread > 0 && <span className="dotn" aria-label={`${unread} okunmamış`} />}
            </span>
          </Link>
        ))}
        <button type="button" className={`ni${activeKey === "menu" ? " on" : ""}`} aria-label="Menü" onClick={onMenu}>
          <span className="ni-ic">
            <Icon name="menu" />
          </span>
        </button>
      </div>
      {onQuick && (
        <button type="button" className={`fab${quickOpen ? " open" : ""}`} aria-label="Hızlı işlemler" aria-expanded={quickOpen} onClick={onQuick}>
          <Icon name="plus" />
        </button>
      )}
    </nav>
  );
}

/** Geniş ekranda soldaki cam ray: bütün menü, ikon ve adıyla; altta hızlı işlemler ve çıkış. */
function Rail({ items, isActive, unread, onQuick }: { items: NavItem[]; isActive: (href: string) => boolean; unread: number; onQuick?: () => void }) {
  const { me } = useSession();
  return (
    <nav className="sb-rail" aria-label="Ana menü">
      <div className="sb-rail-org">{me.organization.branding.displayName}</div>
      {(me.contexts?.length ?? 0) > 1 && <ContextSwitcher contexts={me.contexts ?? []} />}
      <ul>
        {items.map((n) => (
          <li key={n.href}>
            <Link href={n.href} className={`sb-ri${isActive(n.href) ? " on" : ""}`} aria-current={isActive(n.href) ? "page" : undefined}>
              <Icon name={n.icon} />
              <span>{n.label}</span>
              {n.href === "/bildirimler" && unread > 0 && (
                <span className="badge bad" aria-label={`${unread} okunmamış`}>
                  {unread}
                </span>
              )}
            </Link>
          </li>
        ))}
      </ul>
      {onQuick && (
        <Button icon="plus" fill onClick={onQuick}>
          Hızlı işlem
        </Button>
      )}
      <SignOutButton fill />
    </nav>
  );
}
