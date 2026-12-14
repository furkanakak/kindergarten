import type { Metadata } from "next";
import { ParentDetail } from "@/features/parents/parent-detail";

export const metadata: Metadata = { title: "Veli" };

/** Oturum alanı tarayıcıda çizilir; anında gezinme doğrulaması uygulanmaz (bkz. (app)/layout.tsx). */
export const instant = false;

export default function ParentDetailPage() {
  return <ParentDetail />;
}
