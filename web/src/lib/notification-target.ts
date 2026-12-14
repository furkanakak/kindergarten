import type { NotificationDto } from "@/api/schema";
import { isGuardian, type Viewer } from "./access";
import { isRouteVisible } from "./navigation";

/**
 * Bildirime tıklayınca açılacak ekran. Tür adları ve veri anahtarları sözleşmeden gelir (`meta.notificationTypes`);
 * bilinmeyen tür ya da kullanıcının göremediği ekran için `null` döner (bildirim yalnızca okundu işaretlenir).
 */
export function notificationHref(n: Pick<NotificationDto, "type" | "data">, viewer: Viewer): string | null {
  const data = n.data ?? {};
  const guardian = isGuardian(viewer);
  const href = ((): string | null => {
    switch (n.type) {
      case "announcement":
        return "/duyurular";
      case "event":
        return "/etkinlikler";
      case "poll":
        return "/anketler";
      case "absence":
        return "/yoklama";
      case "medication_added":
      case "medication_given":
        return "/ilaclar";
      case "vaccination_added":
        return guardian ? "/asilar" : data.participantId ? `/cocuklar/${data.participantId}` : null;
      case "handover":
        return guardian ? "/" : "/teslim";
      case "media":
        return "/galeri";
      case "message":
        return data.threadId ? `/mesajlar?k=${encodeURIComponent(data.threadId)}` : "/mesajlar";
      case "fee_reminder":
        return "/aidat";
      case "institution_notice":
        return "/ayarlar";
      default:
        return null;
    }
  })();
  if (!href) return null;
  return isRouteVisible(href.split("?")[0], viewer) ? href : null;
}
