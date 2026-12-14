import type { Metadata } from "next";
import { HandoverScreen } from "@/features/handover/handover-screen";

export const metadata: Metadata = { title: "Teslim ve servis" };

/** Oturum alanı tarayıcıda çizilir; anında gezinme doğrulaması uygulanmaz (bkz. (app)/layout.tsx). */
export const instant = false;

export default function HandoverPage() {
  return <HandoverScreen />;
}
