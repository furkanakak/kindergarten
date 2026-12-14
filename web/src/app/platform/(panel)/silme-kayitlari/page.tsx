import type { Metadata } from "next";
import { DeletionsScreen } from "@/features/platform/deletions";

export const metadata: Metadata = { title: "Silme kayıtları · Platform Yönetimi" };

export default function Page() {
  return <DeletionsScreen />;
}
