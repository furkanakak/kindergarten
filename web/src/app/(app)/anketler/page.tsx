import type { Metadata } from "next";
import { PollsScreen } from "@/features/polls/polls-screen";

export const metadata: Metadata = { title: "Anketler" };

/** Oturum alanı tarayıcıda çizilir; anında gezinme doğrulaması uygulanmaz (bkz. (app)/layout.tsx). */
export const instant = false;

export default function PollsPage() {
  return <PollsScreen />;
}
