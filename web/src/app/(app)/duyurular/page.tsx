import type { Metadata } from "next";
import { AnnouncementsScreen } from "@/features/announcements/announcements-screen";

export const metadata: Metadata = { title: "Duyurular" };

/** Oturum alanı tarayıcıda çizilir; anında gezinme doğrulaması uygulanmaz (bkz. (app)/layout.tsx). */
export const instant = false;

export default function AnnouncementsPage() {
  return <AnnouncementsScreen />;
}
