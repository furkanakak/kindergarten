import type { MetadataRoute } from "next";
import { siteConfig } from "@/lib/site-config";

/** Arama motorları tanıtım sitesini tarar; Platform Yönetimi ve oturum/BFF adresleri dışarıda kalır. */
export default function robots(): MetadataRoute.Robots {
  return {
    rules: { userAgent: "*", allow: "/", disallow: ["/platform", "/bff", "/session"] },
    sitemap: `${siteConfig.siteUrl}/sitemap.xml`,
  };
}
