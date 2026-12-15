import type { Metadata } from "next";
import { LandingPage } from "@/features/landing/landing-page";
import { siteConfig } from "@/lib/site-config";

/**
 * Web'in giriş sayfası: tanıtım sitesi. Web artık uygulamanın bir platformu değildir (veli ve personel Android, iOS ve
 * masaüstü uygulamasını kullanır); oturum gerektirmez, girişe yönlendirmez. Platform Yönetimi /platform altında kalır.
 */
export const metadata: Metadata = {
  title: { absolute: `${siteConfig.brandName} · Kreş ile aile arasında tek uygulama` },
  description: siteConfig.tagline,
};

export default function Home() {
  return <LandingPage />;
}
