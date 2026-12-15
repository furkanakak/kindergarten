import { ContactPage } from "@/features/landing/site-pages";
import { pageMetadata } from "@/lib/seo";

export const metadata = pageMetadata({
  path: "/iletisim",
  title: "İletişim",
  description: "Kreşiniz için soru ya da talebinizi yazın, size dönelim.",
});

export default function Page() {
  return <ContactPage />;
}
