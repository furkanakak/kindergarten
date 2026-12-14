import type { Metadata } from "next";
import { MedicationScreen } from "@/features/medication/medication-screen";

export const metadata: Metadata = { title: "İlaçlar" };

/** Oturum alanı tarayıcıda çizilir; anında gezinme doğrulaması uygulanmaz (bkz. (app)/layout.tsx). */
export const instant = false;

export default function MedicationPage() {
  return <MedicationScreen />;
}
