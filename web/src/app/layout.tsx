import type { Metadata } from "next";
import { Geist } from "next/font/google";
import { appName } from "@/lib/brand";
import { Providers } from "./providers";
import "./globals.css";

const sans = Geist({ variable: "--font-sans-family", subsets: ["latin", "latin-ext"] });

export const metadata: Metadata = {
  title: { default: appName, template: `%s · ${appName}` },
  description: "Veli, öğretmen ve kurum yönetimi için kreş uygulaması",
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html lang="tr" className={sans.variable}>
      <body className="min-h-screen font-sans">
        <Providers>{children}</Providers>
      </body>
    </html>
  );
}
