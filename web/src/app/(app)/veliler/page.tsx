import type { Metadata } from "next";
import { ParentsScreen } from "@/features/parents/parents-screen";

export const metadata: Metadata = { title: "Veliler" };

export default function ParentsPage() {
  return <ParentsScreen />;
}
