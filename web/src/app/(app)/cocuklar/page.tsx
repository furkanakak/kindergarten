import type { Metadata } from "next";
import { ChildrenScreen } from "@/features/children/children-screen";

export const metadata: Metadata = { title: "Çocuklar" };

/** Oturum alanı tarayıcıda çizilir; anında gezinme doğrulaması uygulanmaz (bkz. (app)/layout.tsx). */
export const instant = false;

export default function ChildrenPage() {
  return <ChildrenScreen />;
}
