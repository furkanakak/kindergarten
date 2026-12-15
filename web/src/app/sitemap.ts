import type { MetadataRoute } from "next";
import { posts } from "@/features/blog/posts";
import { publicPages } from "@/lib/seo";
import { siteConfig } from "@/lib/site-config";

/** Site haritası: tanıtım sitesinin sayfaları ve blog yazıları (Platform Yönetimi ve eski uygulama ekranları yok). */
export default function sitemap(): MetadataRoute.Sitemap {
  return [
    ...publicPages.map((path) => ({ url: `${siteConfig.siteUrl}${path === "/" ? "" : path}` })),
    ...posts.map((p) => ({ url: `${siteConfig.siteUrl}/blog/${p.slug}`, lastModified: p.date })),
  ];
}
