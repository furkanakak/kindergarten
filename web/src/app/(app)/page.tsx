import { Home } from "@/features/home/home";

/** Oturum alanı tarayıcıda çizilir; anında gezinme doğrulaması uygulanmaz (bkz. (app)/layout.tsx). */
export const instant = false;

export default function HomePage() {
  return <Home />;
}
