import type { Metadata } from "next";
import { ContactRequestsScreen } from "@/features/platform/contact-requests";

export const metadata: Metadata = { title: "Talepler / İletişim · Platform Yönetimi" };

export default function Page() {
  return <ContactRequestsScreen />;
}
