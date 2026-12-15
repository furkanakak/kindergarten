import { ScreensPage } from "@/features/landing/screens-page";
import { pageMetadata } from "@/lib/seo";

export const metadata = pageMetadata({
  path: "/ekranlar",
  title: "Ekranlar",
  description: "Veli ve personel ekranları: günlük rapor, akış, teslim, ilaç, mesajlar, yoklama ve masaüstü uygulaması.",
});

export default function Page() {
  return <ScreensPage />;
}
