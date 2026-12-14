import type { Metadata } from "next";
import { PlansScreen } from "@/features/platform/plans";

export const metadata: Metadata = { title: "Paketler · Platform Yönetimi" };

export default function Page() {
  return <PlansScreen />;
}
