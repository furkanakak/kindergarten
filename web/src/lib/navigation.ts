import type { IconName } from "@/components/ui/icons-data";
import { can, canOpenGuardians, isGuardian, type Viewer } from "./access";

/**
 * Menü. Her öğe, arkasındaki uç noktayı çağırabilen kullanıcıya görünür; böylece rol, izin ve
 * kurumun açtığı modüller tek kaynaktan (sözleşmeden üretilen erişim tablosu) belirlenir.
 * Aynı adres veli ve personele farklı ekran gösterebilir (ör. /aidat).
 */
export interface NavItem {
  href: string;
  label: string;
  /** Şeker Bulut ikonu; rengi modülün rengidir. */
  icon: IconName;
  visible: (viewer: Viewer) => boolean;
}

const guardian = (v: Viewer) => isGuardian(v);
const staff = (v: Viewer) => !isGuardian(v);

export const navigation: NavItem[] = [
  { href: "/", label: "Ana sayfa", icon: "home", visible: () => true },
  { href: "/yoklama", label: "Yoklama", icon: "att", visible: (v) => staff(v) && can(v, "GET /api/groups/{groupId}/attendance") },
  { href: "/gunluk-rapor", label: "Günlük rapor", icon: "meal", visible: (v) => staff(v) && can(v, "GET /api/groups/{groupId}/daily-reports") },
  {
    href: "/ilaclar",
    label: "İlaçlar",
    icon: "med",
    visible: (v) =>
      guardian(v) ? can(v, "GET /api/participants/{participantId}/medications") : can(v, "GET /api/groups/{groupId}/medication-doses"),
  },
  { href: "/asilar", label: "Aşı kartı", icon: "vac", visible: (v) => guardian(v) && can(v, "GET /api/participants/{participantId}/vaccinations") },
  { href: "/teslim", label: "Teslim ve servis", icon: "bus", visible: (v) => staff(v) && can(v, "GET /api/groups/{groupId}/handovers") },
  { href: "/galeri", label: "Fotoğraf ve video", icon: "gal", visible: (v) => can(v, "GET /api/media") },
  { href: "/duyurular", label: "Duyurular", icon: "ann", visible: (v) => can(v, "GET /api/announcements") },
  { href: "/etkinlikler", label: "Etkinlik takvimi", icon: "cal", visible: (v) => can(v, "GET /api/events") },
  { href: "/mesajlar", label: "Mesajlar", icon: "msg", visible: (v) => can(v, "GET /api/threads") },
  { href: "/anketler", label: "Anketler", icon: "poll", visible: (v) => can(v, "GET /api/polls") },
  { href: "/yemek-listesi", label: "Yemek listesi", icon: "menu", visible: (v) => can(v, "GET /api/menus") },
  {
    href: "/aidat",
    label: "Aidat",
    icon: "fee",
    visible: (v) => (guardian(v) ? can(v, "GET /api/participants/{participantId}/fees") : can(v, "GET /api/fees/periods")),
  },
  { href: "/cocuklar", label: "Çocuklar", icon: "child", visible: (v) => staff(v) && can(v, "GET /api/groups/{groupId}/participants") },
  { href: "/veliler", label: "Veliler", icon: "users", visible: (v) => canOpenGuardians(v) },
  { href: "/bildirimler", label: "Bildirimler", icon: "bell", visible: () => true },
  { href: "/kvkk", label: "Gizlilik ve onaylar", icon: "lock", visible: () => true },
  { href: "/personel", label: "Personel", icon: "users", visible: (v) => can(v, "GET /api/staff") },
  { href: "/ayarlar", label: "Kurum ayarları", icon: "gear", visible: (v) => can(v, "GET /api/organization/settings") },
];

export function visibleNavigation(viewer: Viewer): NavItem[] {
  return navigation.filter((item) => item.visible(viewer));
}

/** Bir adres bu kullanıcıya açık mı? Menüde olmayan bir sayfaya doğrudan gelinirse kullanılır. */
export function isRouteVisible(pathname: string, viewer: Viewer): boolean {
  const item = [...navigation]
    .sort((a, b) => b.href.length - a.href.length)
    .find((n) => pathname === n.href || (n.href !== "/" && pathname.startsWith(`${n.href}/`)));
  return item ? item.visible(viewer) : true;
}

/**
 * Telefonda alt menüde görünen adresler (Şeker Bulut: dört düğme ve Menü). Görünmeyenler sırayla atlanır;
 * gerisi Menü sayfasındadır.
 */
const barOrder = ["/", "/yoklama", "/galeri", "/mesajlar", "/bildirimler"];

export function barNavigation(viewer: Viewer): NavItem[] {
  const visible = visibleNavigation(viewer);
  return barOrder.map((href) => visible.find((n) => n.href === href)).filter((n): n is NavItem => !!n).slice(0, 4);
}
