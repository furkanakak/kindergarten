"use client";

import { useSyncExternalStore } from "react";

/**
 * Giriş ekranında hangi kurumun markasının gösterileceği. Kurum, velilerine ve personeline
 * `/giris?kurum=papatya` adresini verir; ilk ziyarette kısa ad tarayıcıda saklanır ve sonraki girişlerde
 * adres parametresi olmadan da aynı marka gelir. Oturum açılınca kurumun kendi kısa adı saklanır.
 */
const STORAGE_KEY = "kres.kurum";
const SLUG = /^[a-z0-9][a-z0-9-]{1,38}[a-z0-9]$/;

export function rememberBrandSlug(slug: string | null | undefined) {
  if (!slug || !SLUG.test(slug)) return;
  try {
    localStorage.setItem(STORAGE_KEY, slug);
  } catch {
    // Gizli sekme ya da kapalı depolama: marka yalnızca bu ziyarette adres parametresinden gelir.
  }
}

function readSlug(): string | null {
  const fromUrl = new URLSearchParams(window.location.search).get("kurum")?.trim().toLowerCase() ?? null;
  if (fromUrl && SLUG.test(fromUrl)) {
    rememberBrandSlug(fromUrl);
    return fromUrl;
  }
  try {
    return localStorage.getItem(STORAGE_KEY);
  } catch {
    return null;
  }
}

const noop = () => () => {};

/** Sunucuda null; tarayıcıda adres parametresi ya da saklanan kısa ad. */
export function useBrandSlug(): string | null {
  return useSyncExternalStore(noop, readSlug, () => null);
}
