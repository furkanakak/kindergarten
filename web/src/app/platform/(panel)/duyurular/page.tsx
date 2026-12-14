import type { Metadata } from "next";
import { PlatformAnnouncementsScreen } from "@/features/platform/announcements";

export const metadata: Metadata = { title: "Duyurular · Platform Yönetimi" };

export default function Page() {
  return <PlatformAnnouncementsScreen />;
}
