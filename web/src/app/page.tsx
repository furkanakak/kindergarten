import { LandingPage } from "@/features/landing/landing-page";
import { pageMetadata } from "@/lib/seo";
import { siteConfig } from "@/lib/site-config";

/**
 * Web'in giriş sayfası: tanıtım sitesinin ana sayfası. Web artık uygulamanın bir platformu değildir (veli ve personel
 * Android, iOS ve masaüstü uygulamasını kullanır); oturum gerektirmez, girişe yönlendirmez. Platform Yönetimi
 * /platform altında kalır. Diğer sayfalar: /ozellikler, /ekranlar, /blog, /sss, /iletisim, /yasal.
 */
export const metadata = pageMetadata({ path: "/", description: siteConfig.tagline });

export default function Home() {
  return <LandingPage />;
}
