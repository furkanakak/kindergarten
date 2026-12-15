import { FeaturesPage } from "@/features/landing/site-pages";
import { pageMetadata } from "@/lib/seo";

export const metadata = pageMetadata({
  path: "/ozellikler",
  title: "Özellikler",
  description: "Yoklama, günlük rapor, yemek listesi, ilaç, teslim, mesajlar, duyurular, anketler, galeri, takvim, aidat, ödev, görüşme defteri, ders programı ve KVKK.",
});

export default function Page() {
  return <FeaturesPage />;
}
