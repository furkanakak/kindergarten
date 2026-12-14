import { can, isGuardian, type Viewer } from "./access";

/**
 * Menü. Her öğe, arkasındaki uç noktayı çağırabilen kullanıcıya görünür; böylece rol, izin ve
 * kurumun açtığı modüller tek kaynaktan (sözleşmeden üretilen erişim tablosu) belirlenir.
 * Aynı adres veli ve personele farklı ekran gösterebilir (ör. /aidat).
 */
export interface NavItem {
  href: string;
  label: string;
  visible: (viewer: Viewer) => boolean;
}

const guardian = (v: Viewer) => isGuardian(v);
const staff = (v: Viewer) => !isGuardian(v);

export const navigation: NavItem[] = [
  { href: "/", label: "Ana sayfa", visible: () => true },
  { href: "/yoklama", label: "Yoklama", visible: (v) => staff(v) && can(v, "GET /api/groups/{groupId}/attendance") },
  { href: "/gunluk-rapor", label: "Günlük rapor", visible: (v) => staff(v) && can(v, "GET /api/groups/{groupId}/daily-reports") },
  {
    href: "/ilaclar",
    label: "İlaçlar",
    visible: (v) =>
      guardian(v) ? can(v, "GET /api/participants/{participantId}/medications") : can(v, "GET /api/groups/{groupId}/medication-doses"),
  },
  { href: "/asilar", label: "Aşı kartı", visible: (v) => guardian(v) && can(v, "GET /api/participants/{participantId}/vaccinations") },
  { href: "/teslim", label: "Teslim ve servis", visible: (v) => staff(v) && can(v, "GET /api/groups/{groupId}/handovers") },
  { href: "/galeri", label: "Fotoğraf ve video", visible: (v) => can(v, "GET /api/media") },
  { href: "/duyurular", label: "Duyurular", visible: (v) => can(v, "GET /api/announcements") },
  { href: "/etkinlikler", label: "Etkinlik takvimi", visible: (v) => can(v, "GET /api/events") },
  { href: "/mesajlar", label: "Mesajlar", visible: (v) => can(v, "GET /api/threads") },
  { href: "/anketler", label: "Anketler", visible: (v) => can(v, "GET /api/polls") },
  { href: "/yemek-listesi", label: "Yemek listesi", visible: (v) => can(v, "GET /api/menus") },
  {
    href: "/aidat",
    label: "Aidat",
    visible: (v) => (guardian(v) ? can(v, "GET /api/participants/{participantId}/fees") : can(v, "GET /api/fees/periods")),
  },
  { href: "/cocuklar", label: "Çocuklar", visible: (v) => staff(v) && can(v, "GET /api/groups/{groupId}/participants") },
  { href: "/bildirimler", label: "Bildirimler", visible: () => true },
  { href: "/kvkk", label: "Gizlilik ve onaylar", visible: () => true },
  { href: "/personel", label: "Personel", visible: (v) => can(v, "GET /api/staff") },
  { href: "/ayarlar", label: "Kurum ayarları", visible: (v) => can(v, "GET /api/organization/settings") },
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
