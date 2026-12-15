import { BlogListPage } from "@/features/blog/blog-pages";
import { pageMetadata } from "@/lib/seo";

export const metadata = pageMetadata({
  path: "/blog",
  title: "Blog",
  description: "Kreş ile aile iletişimi, KVKK, günlük rapor ve teslim güvenliği üzerine pratik yazılar.",
});

export default function Page() {
  return <BlogListPage />;
}
