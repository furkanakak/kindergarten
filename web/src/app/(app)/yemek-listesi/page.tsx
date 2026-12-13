import type { Metadata } from "next";
import { MenuScreen } from "@/features/menu/menu-screen";

export const metadata: Metadata = { title: "Yemek listesi" };

/** Oturum alanı tarayıcıda çizilir; anında gezinme doğrulaması uygulanmaz (bkz. (app)/layout.tsx). */
export const instant = false;

export default function MenuPage() {
  return <MenuScreen />;
}
