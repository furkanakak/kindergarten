/**
 * Tanıtım sitesinin renkleri: uygulamanın Şeker Bulut renkleriyle BİREBİR aynı. Ayrı bir web paleti yoktur.
 *
 * Kaynak (asıl doğru): composeApp › ui/theme/SekerBulut.kt (`SekerBulut.light`, `SekerBulut.dark`, `forBrand`,
 * `BrandColors`) ve shared › model/Branding.kt (`BrandPalettes.default`, "Orman yeşili"). Uygulama temayı kurumun
 * marka renginden `SekerBulut.forBrand(brand, dark)` ile kurar; kurum rengi olmayan tanıtım sitesi varsayılan paletin
 * ana rengini kullanır. Aşağıdaki sabitler o dosyalardaki değerlerin kopyasıdır ve hesap aynı sırayla yapılır.
 * `seker-bulut-tokens.test.ts` Kotlin dosyalarını okuyup sabitlerin aynı kaldığını denetler; değişirse test düşer.
 *
 * CSS değişkenleri buradan üretilir: `npm run tokens:generate` → src/features/landing/landing-tokens.css
 * (elle değiştirilmez; testi üretilen dosyanın güncel olduğunu da denetler).
 *
 * Bu dosya bağımlılıksızdır (Node betiği doğrudan çalıştırır); "@/..." içe aktarması eklenmez.
 */

/** SekerBulut.light (SekerBulut.kt). */
export const kotlinLight = {
  bg: "#FFF4F8",
  surface: "#FFFFFF",
  surface2: "#FFE9F1",
  ink: "#3B2D52",
  muted: "#76688C",
  line: "#F2D9E4",
  c1: "#4FCFAE",
  c2: "#FFC54D",
  c3: "#A68BFF",
  c4: "#5DBBFF",
  c5: "#FF8A65",
  danger: "#E0434D",
  ok: "#1FA67A",
} as const;

/** SekerBulut.dark: light.copy(...) ile değişen değerler (SekerBulut.kt). */
export const kotlinDark = {
  bg: "#1B1527",
  surface: "#271F37",
  surface2: "#33294A",
  ink: "#F7F0FF",
  muted: "#B8AACE",
  line: "#3D3254",
} as const;

/** BrandPalettes.default (Branding.kt): "Orman yeşili" ana rengi ve üzerindeki yazı. */
export const defaultPrimary = "#2F7D6D";
export const defaultOnPrimary = "#FFFFFF";

/** SekerBulut.forBrand sabitleri (SekerBulut.kt). */
export const forBrandConstants = {
  darkBase: "#17151F",
  darkCard: "#23202C",
  darkMutedBase: "#B4B0C2",
  lightInk: "#2E2A3A",
  lightMutedBase: "#6E6A7C",
  shadowBase: "#2A2440",
} as const;

type Rgb = [number, number, number];

function rgb(hex: string): Rgb {
  const n = hex.replace("#", "");
  return [0, 2, 4].map((i) => parseInt(n.slice(i, i + 2), 16) / 255) as Rgb;
}

function hex([r, g, b]: Rgb): string {
  return `#${[r, g, b].map((x) => Math.round(Math.min(1, Math.max(0, x)) * 255).toString(16).padStart(2, "0")).join("").toUpperCase()}`;
}

/** SekerBulut.kt `mix`: CSS color-mix(in srgb, a f, b) (opak renkler). */
export function mix(a: string, fraction: number, b: string): string {
  const x = rgb(a);
  const y = rgb(b);
  return hex(x.map((v, i) => v * fraction + y[i] * (1 - fraction)) as Rgb);
}

/** WCAG göreli parlaklık ve karşıtlık oranı (testlerde kullanılır). */
export function contrast(a: string, b: string): number {
  const lum = (h: string) => {
    const [r, g, bl] = rgb(h).map((c) => (c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4));
    return 0.2126 * r + 0.7152 * g + 0.0722 * bl;
  };
  const [hi, lo] = [lum(a), lum(b)].sort((p, q) => q - p);
  return (hi + 0.05) / (lo + 0.05);
}

export interface ThemeTokens {
  bg: string;
  surface: string;
  surface2: string;
  ink: string;
  muted: string;
  line: string;
  c1: string;
  c2: string;
  c3: string;
  c4: string;
  c5: string;
  danger: string;
  ok: string;
  /** Marka (ana) rengi: düğmeler, seçili öğe. */
  brand: string;
  onBrand: string;
  /** BrandColors.soft: color-mix(brand 15%, surface). */
  brandSoft: string;
  /** BrandColors.ink: bağlantı ve etiket yazısı. */
  brandInk: string;
  /** BrandColors.cloud(): başlıktaki bulutlar. */
  cloud: string;
  /** SekerBulutTokens.shadow (rgba). */
  shadow: string;
  /** SekerBulutTokens.deepShadow: pencere / telefon çerçevesi ve alt bilgi zemini (açık tema). */
  deepShadow: string;
  /**
   * Yazı olarak kullanılan [ok] ve [danger]: uygulamanın BrandColors.ink kuralıyla (açıkta %72 + siyah, koyuda
   * %55 + beyaz) koyulaştırılır / açılır; ok ve danger doğrudan yazı olunca WCAG AA (4.5) karşılanmıyor.
   */
  okInk: string;
  dangerInk: string;
}

/** BrandColors.ink kuralı: açık temada rengin koyusu, koyu temada açığı. */
function inkOf(color: string, dark: boolean): string {
  return dark ? mix(color, 0.55, "#FFFFFF") : mix(color, 0.72, "#000000");
}

/** SekerBulut.forBrand(brand, dark) + BrandColors(brand, onBrand, tokens). */
export function themeTokens(dark: boolean, brand: string = defaultPrimary, onBrand: string = defaultOnPrimary): ThemeTokens {
  const k = forBrandConstants;
  const base = dark
    ? {
        ...kotlinLight,
        ...kotlinDark,
        bg: mix(brand, 0.06, k.darkBase),
        surface: mix(brand, 0.05, k.darkCard),
        surface2: mix(brand, 0.12, k.darkCard),
        line: mix(brand, 0.2, k.darkCard),
        muted: mix(brand, 0.2, k.darkMutedBase),
      }
    : {
        ...kotlinLight,
        bg: mix(brand, 0.05, "#FFFFFF"),
        surface: "#FFFFFF",
        surface2: mix(brand, 0.09, "#FFFFFF"),
        line: mix(brand, 0.18, "#FFFFFF"),
        ink: k.lightInk,
        muted: mix(brand, 0.18, k.lightMutedBase),
      };
  const shadowRgb = rgb(mix(brand, 0.45, k.shadowBase)).map((c) => Math.round(c * 255));
  return {
    ...base,
    brand,
    onBrand,
    brandSoft: mix(brand, 0.15, base.surface),
    brandInk: inkOf(brand, dark),
    cloud: dark ? mix(base.surface, 0.82, brand) : base.surface,
    shadow: dark ? "rgba(0, 0, 0, 0.6)" : `rgba(${shadowRgb.join(", ")}, 0.26)`,
    deepShadow: dark ? "#000000" : mix(brand, 0.55, k.shadowBase),
    okInk: inkOf(base.ok, dark),
    dangerInk: inkOf(base.danger, dark),
  };
}

/** Şeker Bulut belirteci → landing.css değişkeni. */
const cssNames: Record<keyof ThemeTokens, string> = {
  bg: "--lp-bg",
  surface: "--lp-surface",
  surface2: "--lp-surface2",
  ink: "--lp-ink",
  muted: "--lp-muted",
  line: "--lp-line",
  c1: "--lp-c1",
  c2: "--lp-c2",
  c3: "--lp-c3",
  c4: "--lp-c4",
  c5: "--lp-c5",
  danger: "--lp-danger",
  ok: "--lp-ok",
  brand: "--lp-brand",
  onBrand: "--lp-on-brand",
  brandSoft: "--lp-brand-soft",
  brandInk: "--lp-brand-ink",
  cloud: "--lp-cloud",
  shadow: "--lp-shadow-color",
  deepShadow: "--lp-deep",
  okInk: "--lp-ok-ink",
  dangerInk: "--lp-danger-ink",
};

/** Bir temanın CSS değişkenleri (ad → değer). */
export function cssVariables(dark: boolean): Record<string, string> {
  const t = themeTokens(dark);
  return Object.fromEntries((Object.keys(cssNames) as (keyof ThemeTokens)[]).map((key) => [cssNames[key], t[key]]));
}

function block(selector: string, dark: boolean, indent = ""): string {
  const vars = Object.entries(cssVariables(dark)).map(([n, v]) => `${indent}  ${n}: ${v};`);
  return [`${indent}${selector} {`, ...vars, `${indent}  color-scheme: ${dark ? "dark" : "light"};`, `${indent}}`].join("\n");
}

/** landing-tokens.css içeriği (üretilir; bkz. scripts/generate-landing-tokens.mts). */
export function landingTokensCss(): string {
  const darkBg = themeTokens(true).bg;
  const lightBg = themeTokens(false).bg;
  return [
    "/*",
    " * ÜRETİLDİ — elle değiştirmeyin. Kaynak: src/lib/seker-bulut-tokens.ts (uygulamanın SekerBulut.kt renkleri).",
    " * Yeniden üretmek için: npm run tokens:generate",
    " * Tema <html data-lp-theme=\"light|dark\"> ile seçilir; öznitelik yoksa (JavaScript kapalı) sistem tercihi geçerlidir.",
    " */",
    block(".lp", false),
    `body:has(.lp) { background: ${lightBg}; }`,
    block(':root[data-lp-theme="dark"] .lp', true),
    `:root[data-lp-theme="dark"] body:has(.lp) { background: ${darkBg}; }`,
    "@media (prefers-color-scheme: dark) {",
    block(':root:not([data-lp-theme]) .lp', true, "  "),
    `  :root:not([data-lp-theme]) body:has(.lp) { background: ${darkBg}; }`,
    "}",
    "",
  ].join("\n");
}
