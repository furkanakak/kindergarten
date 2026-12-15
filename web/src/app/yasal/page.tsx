import type { Metadata } from "next";
import { LegalPage } from "@/features/landing/legal-page";
import { siteConfig } from "@/lib/site-config";

export const metadata: Metadata = {
  title: { absolute: `Yasal metinler · ${siteConfig.brandName}` },
  description: "KVKK aydınlatma metni, gizlilik politikası, kullanım koşulları ve çerez politikası.",
};

export default function Page() {
  return <LegalPage />;
}
