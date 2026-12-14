import type { Metadata } from "next";
import { FeesScreen } from "@/features/fees/fees-screen";

export const metadata: Metadata = { title: "Aidat" };

/** Oturum alanı tarayıcıda çizilir; anında gezinme doğrulaması uygulanmaz (bkz. (app)/layout.tsx). */
export const instant = false;

export default function FeesPage() {
  return <FeesScreen />;
}
