import type { Metadata } from "next";
import { siteConfig } from "./site-config";

/**
 * Tanıtım sitesi sayfalarının başlık, açıklama, kanonik adres ve paylaşım kartı (Open Graph / Twitter) bilgisi.
 * Başlık "<sayfa> · <marka>" biçimindedir; ana sayfa `title` vermez ve marka adıyla başlar.
 */
export function pageMetadata({
  path,
  title,
  description,
  type = "website",
  publishedTime,
}: {
  path: string;
  title?: string;
  description: string;
  type?: "website" | "article";
  publishedTime?: string;
}): Metadata {
  const fullTitle = title ? `${title} · ${siteConfig.brandName}` : `${siteConfig.brandName} · Kreş ile aile arasında tek uygulama`;
  return {
    metadataBase: new URL(siteConfig.siteUrl),
    title: { absolute: fullTitle },
    description,
    alternates: { canonical: path },
    openGraph: {
      type,
      url: path,
      siteName: siteConfig.brandName,
      locale: "tr_TR",
      title: fullTitle,
      description,
      ...(publishedTime ? { publishedTime } : {}),
    },
    twitter: { card: "summary", title: fullTitle, description },
  };
}

/** Site haritasındaki ve menüdeki herkese açık sayfalar (blog yazıları ayrıca eklenir). */
export const publicPages = ["/", "/ozellikler", "/ekranlar", "/blog", "/sss", "/iletisim", "/yasal"] as const;
