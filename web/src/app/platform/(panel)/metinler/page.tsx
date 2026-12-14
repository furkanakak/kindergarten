import type { Metadata } from "next";
import { TextsScreen } from "@/features/platform/texts";

export const metadata: Metadata = { title: "Diller ve metinler · Platform Yönetimi" };

export default function Page() {
  return <TextsScreen />;
}
