"use client";

import { useState } from "react";

/**
 * Sunucunun verdiği süreli, imzalı görsel linkleri için. Bu linkler kısa ömürlü olduğundan
 * next/image optimizasyon önbelleğine uygun değildir; doğrudan <img> kullanırız.
 * Görsel açılamazsa (süresi dolmuş link, bozuk dosya) kırık resim yerine sade bir yer tutucu gösterilir.
 */
export function RemoteImage({ src, alt, className = "" }: { src: string; alt: string; className?: string }) {
  const [failed, setFailed] = useState(false);
  if (failed) {
    return (
      <span role="img" aria-label={alt || "Görsel açılamadı"} className={`flex items-center justify-center bg-stone-200 text-xs text-stone-500 ${className}`}>
        Görsel açılamadı
      </span>
    );
  }
  // eslint-disable-next-line @next/next/no-img-element -- süreli imzalı link; bkz. yukarıdaki açıklama
  return <img src={src} alt={alt} loading="lazy" onError={() => setFailed(true)} className={className} />;
}

export function Avatar({ name, photoUrl, size = "md" }: { name: string; photoUrl?: string | null; size?: "sm" | "md" | "lg" }) {
  // Şeker Bulut yüz boyları: 32 / 46 (liste satırı) / 64.
  const sizing = { sm: "size-8 text-xs", md: "size-[46px] text-base", lg: "size-16 text-xl" }[size];
  if (photoUrl) return <RemoteImage src={photoUrl} alt={name} className={`${sizing} shrink-0 rounded-full object-cover`} />;
  const initials = name
    .split(" ")
    .map((part) => part[0])
    .slice(0, 2)
    .join("")
    .toLocaleUpperCase("tr-TR");
  return (
    <span
      className={`${sizing} inline-flex shrink-0 items-center justify-center rounded-full bg-[var(--brand-soft)] font-heading font-extrabold text-[var(--brand-ink)]`}
      aria-hidden
    >
      {initials}
    </span>
  );
}
