import type { Metadata } from "next";
import { PlatformMessagesScreen } from "@/features/platform/messages";

export const metadata: Metadata = { title: "Mesajlar · Platform Yönetimi" };

export default function Page() {
  return <PlatformMessagesScreen />;
}
