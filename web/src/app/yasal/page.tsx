import { LegalPage } from "@/features/landing/legal-page";
import { pageMetadata } from "@/lib/seo";

export const metadata = pageMetadata({
  path: "/yasal",
  title: "Yasal metinler",
  description: "KVKK aydınlatma metni, gizlilik politikası, kullanım koşulları ve çerez politikası.",
});

export default function Page() {
  return <LegalPage />;
}
