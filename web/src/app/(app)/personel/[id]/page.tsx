import type { Metadata } from "next";
import { StaffDetail } from "@/features/staff/staff-detail";

export const metadata: Metadata = { title: "Personel" };

/** Oturum alanı tarayıcıda çizilir; anında gezinme doğrulaması uygulanmaz (bkz. (app)/layout.tsx). */
export const instant = false;

export default function StaffDetailPage() {
  return <StaffDetail />;
}
