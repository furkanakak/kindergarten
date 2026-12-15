import type { Metadata } from "next";
import { PaymentsScreen } from "@/features/platform/payments";

export const metadata: Metadata = { title: "Ödemeler · Platform Yönetimi" };

export default function Page() {
  return <PaymentsScreen />;
}
