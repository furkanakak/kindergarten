import type { NextConfig } from "next";

/**
 * Güvenlik başlıkları. Referrer-Policy "same-origin": şifre ve davet linkleri adreste gizli değer taşır,
 * dış adreslere (depolama, CDN) gönderilen isteklere sızmamalı. Sayfa başka sitelere gömülemez.
 */
const securityHeaders = [
  { key: "X-Content-Type-Options", value: "nosniff" },
  { key: "X-Frame-Options", value: "DENY" },
  { key: "Content-Security-Policy", value: "frame-ancestors 'none'" },
  { key: "Referrer-Policy", value: "same-origin" },
  { key: "Permissions-Policy", value: "camera=(), microphone=(), geolocation=()" },
];

const nextConfig: NextConfig = {
  // Docker imajı için yalnızca gereken dosyaları .next/standalone altına toplar (bkz. Dockerfile).
  output: "standalone",
  async headers() {
    return [{ source: "/(.*)", headers: securityHeaders }];
  },
  cacheComponents: true,
  partialPrefetching: true,
  turbopack: {
    rules: {
      "*.css": {
        loaders: ["@tailwindcss/turbopack"],
        as: "*.css",
      },
    },
  },
};

export default nextConfig;
