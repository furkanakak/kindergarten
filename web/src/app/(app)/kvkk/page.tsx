import type { Metadata } from "next";
import { ConsentDocuments } from "@/features/legal/consent-documents";

export const metadata: Metadata = { title: "Gizlilik ve onaylar" };

/** Oturum alanı tarayıcıda çizilir; anında gezinme doğrulaması uygulanmaz (bkz. (app)/layout.tsx). */
export const instant = false;

export default function PrivacyPage() {
  return <ConsentDocuments mode="review" />;
}
