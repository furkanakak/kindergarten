import type { Metadata } from "next";
import { Gallery } from "@/features/media/gallery";

export const metadata: Metadata = { title: "Fotoğraf ve video" };

/** Oturum alanı tarayıcıda çizilir; anında gezinme doğrulaması uygulanmaz (bkz. (app)/layout.tsx). */
export const instant = false;

export default function GalleryPage() {
  return <Gallery />;
}
