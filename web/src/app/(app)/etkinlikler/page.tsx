import type { Metadata } from "next";
import { EventsScreen } from "@/features/events/events-screen";

export const metadata: Metadata = { title: "Etkinlik takvimi" };

/** Oturum alanı tarayıcıda çizilir; anında gezinme doğrulaması uygulanmaz (bkz. (app)/layout.tsx). */
export const instant = false;

export default function EventsPage() {
  return <EventsScreen />;
}
