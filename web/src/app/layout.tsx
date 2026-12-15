import type { Metadata } from "next";
import localFont from "next/font/local";
import { appName } from "@/lib/brand";
import { themeScript } from "@/lib/landing-theme";
import { Providers } from "./providers";
import "./globals.css";

// Şeker Bulut yazı tipleri (SIL OFL 1.1, licenses/fonts): metin Nunito, başlıklar Baloo 2. Latin + Türkçe alt kümesi.
const sans = localFont({
  variable: "--font-sans-family",
  display: "swap",
  src: [
    { path: "./fonts/nunito_regular.woff2", weight: "400" },
    { path: "./fonts/nunito_semibold.woff2", weight: "600" },
    { path: "./fonts/nunito_bold.woff2", weight: "700" },
    { path: "./fonts/nunito_extrabold.woff2", weight: "800" },
  ],
});
const heading = localFont({
  variable: "--font-heading-family",
  display: "swap",
  src: [
    { path: "./fonts/baloo2_medium.woff2", weight: "500" },
    { path: "./fonts/baloo2_semibold.woff2", weight: "600" },
    { path: "./fonts/baloo2_bold.woff2", weight: "700" },
    { path: "./fonts/baloo2_extrabold.woff2", weight: "800" },
  ],
});

export const metadata: Metadata = {
  title: { default: appName, template: `%s · ${appName}` },
  description: "Veli, öğretmen ve kurum yönetimi için kreş uygulaması",
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    // suppressHydrationWarning: tanıtım sitesinin tema betiği <html>'e data-lp-theme yazar (React çizmeden önce).
    <html lang="tr" className={`${sans.variable} ${heading.variable}`} suppressHydrationWarning>
      <head>
        {/* Tanıtım sitesinin teması boyamadan önce uygulanır (koyu temada parlama olmaz). Yalnızca landing.css okur. */}
        <script dangerouslySetInnerHTML={{ __html: themeScript }} />
      </head>
      <body className="min-h-screen font-sans">
        <Providers>{children}</Providers>
      </body>
    </html>
  );
}
