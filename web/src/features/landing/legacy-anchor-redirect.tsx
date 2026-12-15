"use client";

import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { legacyAnchors } from "./content";

/** Eski tek sayfa bağlantılarını ("/#iletisim" gibi) yeni sayfalara geçirir; # kısmı sunucuya gitmediği için tarayıcıda. */
export function LegacyAnchorRedirect() {
  const router = useRouter();
  useEffect(() => {
    const target = legacyAnchors[window.location.hash];
    if (target) router.replace(target);
  }, [router]);
  return null;
}
