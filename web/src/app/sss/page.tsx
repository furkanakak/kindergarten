import { FaqPage } from "@/features/landing/site-pages";
import { pageMetadata } from "@/lib/seo";

export const metadata = pageMetadata({
  path: "/sss",
  title: "Sık sorulan sorular",
  description: "Tek uygulama, fotoğraf gizliliği, birden fazla kreş, bilgisayardan kullanım ve internetsiz yoklama hakkında sorular ve yanıtlar.",
});

export default function Page() {
  return <FaqPage />;
}
