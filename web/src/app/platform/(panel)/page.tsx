import type { Metadata } from "next";
import { OrganizationsScreen } from "@/features/platform/organizations";

export const metadata: Metadata = { title: "Kurumlar · Platform Yönetimi" };

export default function PlatformHomePage() {
  return <OrganizationsScreen />;
}
