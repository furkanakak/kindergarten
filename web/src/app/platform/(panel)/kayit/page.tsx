import type { Metadata } from "next";
import { AuditScreen } from "@/features/platform/audit";

export const metadata: Metadata = { title: "Değişiklik kaydı · Platform Yönetimi" };

export default function Page() {
  return <AuditScreen />;
}
