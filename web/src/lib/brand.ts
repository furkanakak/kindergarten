/**
 * Kurum markasını temaya uygular. Web'in tek görsel girdisi BrandingDto'dur: ad, logo ve palet.
 * Kontrast kuralları sunucudakiyle aynıdır (shared/model/Branding.kt); sunucu kaydederken yeniden denetler,
 * buradaki hesap yalnızca Platform Yönetimi'nde yazarken uyarmak içindir.
 */
import type { BrandPalette, BrandingDto } from "@/api/schema";

const HEX = /^#[0-9a-fA-F]{6}$/;

export const isHex = (value: string) => HEX.test(value.trim());

export type PaletteKey = keyof BrandPalette;

export const paletteKeys: PaletteKey[] = ["primary", "onPrimary", "secondary", "onSecondary", "background", "surface", "onSurface"];

export const paletteKeyLabel: Record<PaletteKey, string> = {
  primary: "Ana renk",
  onPrimary: "Ana renk üstü yazı",
  secondary: "İkincil renk",
  onSecondary: "İkincil renk üstü yazı",
  background: "Zemin",
  surface: "Kart",
  onSurface: "Yazı",
};

/** Paleti CSS değişkenlerine çevirir; geçersiz palette hiçbir şey yapmaz (varsayılan tema kalır). */
export function brandingStyle(branding: Pick<BrandingDto, "palette"> | undefined | null): Record<string, string> | undefined {
  const p = branding?.palette;
  if (!p || paletteKeys.some((k) => !isHex(p[k]))) return undefined;
  return {
    "--brand": p.primary,
    "--brand-contrast": p.onPrimary,
    "--brand-secondary": p.secondary,
    "--brand-on-secondary": p.onSecondary,
    "--brand-bg": p.background,
    "--brand-surface": p.surface,
    "--brand-ink": p.onSurface,
  };
}

function luminance(hex: string): number {
  const channel = (i: number) => {
    const c = parseInt(hex.slice(i, i + 2), 16) / 255;
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  };
  return 0.2126 * channel(1) + 0.7152 * channel(3) + 0.0722 * channel(5);
}

/** WCAG kontrast oranı (1-21). */
export function contrastRatio(a: string, b: string): number {
  const [la, lb] = [luminance(a), luminance(b)];
  return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
}

/** Verilen zeminde daha okunur yazı rengi. */
export function contrastColor(hex: string): string {
  return contrastRatio("#FFFFFF", hex) >= contrastRatio("#1C1B1F", hex) ? "#FFFFFF" : "#1C1B1F";
}

const checks: [PaletteKey, PaletteKey, number][] = [
  ["onPrimary", "primary", 4.5],
  ["onSecondary", "secondary", 4.5],
  ["onSurface", "surface", 4.5],
  ["onSurface", "background", 4.5],
  ["primary", "surface", 3],
];

/** Okunurluk sorunları (Türkçe); boşsa palet kaydedilebilir. */
export function contrastProblems(p: BrandPalette): string[] {
  const invalid = paletteKeys.filter((k) => !isHex(p[k]));
  if (invalid.length) return [`Renkler #RRGGBB biçiminde olmalı: ${invalid.map((k) => paletteKeyLabel[k]).join(", ")}`];
  return checks.flatMap(([fg, bg, required]) => {
    const ratio = contrastRatio(p[fg], p[bg]);
    return ratio >= required
      ? []
      : [`${paletteKeyLabel[fg]} ile ${paletteKeyLabel[bg]} arasındaki kontrast ${Math.floor(ratio * 100) / 100}:1; en az ${required}:1 olmalı`];
  });
}

export const appName = process.env.NEXT_PUBLIC_APP_NAME || "Kreş";
