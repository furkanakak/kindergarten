import type { Metadata } from "next";
import { Suspense } from "react";
import { Loading } from "@/components/ui/feedback";
import { MessagesScreen } from "@/features/messages/messages-screen";

export const metadata: Metadata = { title: "Mesajlar" };

/** Oturum alanı tarayıcıda çizilir; anında gezinme doğrulaması uygulanmaz (bkz. (app)/layout.tsx). */
export const instant = false;

export default function MessagesPage() {
  return (
    <Suspense fallback={<Loading />}>
      <MessagesScreen />
    </Suspense>
  );
}
