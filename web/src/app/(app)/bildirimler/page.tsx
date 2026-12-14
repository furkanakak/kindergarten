import type { Metadata } from "next";
import { NotificationsScreen } from "@/features/notifications/notifications-screen";

export const metadata: Metadata = { title: "Bildirimler" };

/** Oturum alanı tarayıcıda çizilir; anında gezinme doğrulaması uygulanmaz (bkz. (app)/layout.tsx). */
export const instant = false;

export default function NotificationsPage() {
  return <NotificationsScreen />;
}
