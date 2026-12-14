import type { Metadata } from "next";
import { ChildDetail } from "@/features/children/child-detail";

export const metadata: Metadata = { title: "Çocuk" };

/** Oturum alanı tarayıcıda çizilir; anında gezinme doğrulaması uygulanmaz (bkz. (app)/layout.tsx). */
export const instant = false;

export default function ChildDetailPage() {
  return <ChildDetail />;
}
