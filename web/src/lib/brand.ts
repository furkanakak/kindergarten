/**
 * Kurum rengini temaya uygular. Kuruma özel (white label) uygulamanın tek görsel girdisi
 * BrandingDto'dur: ad, ana renk ve logo.
 */
const HEX = /^#[0-9a-fA-F]{6}$/;

export function brandStyle(primaryColor: string | undefined): Record<string, string> | undefined {
  if (!primaryColor || !HEX.test(primaryColor)) return undefined;
  return { "--brand": primaryColor, "--brand-contrast": contrastColor(primaryColor) };
}

/** Ana rengin üzerindeki yazı için siyah ya da beyaz (WCAG göreli parlaklık). */
export function contrastColor(hex: string): string {
  const channel = (i: number) => {
    const c = parseInt(hex.slice(i, i + 2), 16) / 255;
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  };
  const luminance = 0.2126 * channel(1) + 0.7152 * channel(3) + 0.0722 * channel(5);
  return luminance > 0.4 ? "#1c1917" : "#ffffff";
}

export const appName = process.env.NEXT_PUBLIC_APP_NAME || "Kreş";
