import type { Metadata } from "next";
import { InvoicesScreen } from "@/features/platform/invoices";

export const metadata: Metadata = { title: "Faturalar · Platform Yönetimi" };

export default function Page() {
  return <InvoicesScreen />;
}
