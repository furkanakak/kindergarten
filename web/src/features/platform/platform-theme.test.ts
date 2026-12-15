import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import { contrast, mix, themeTokens } from "@/lib/seker-bulut-tokens";

/** seker-bulut.css'teki Platform Yönetimi koyu tema bloğu (`:root[data-lp-theme=dark] #sb-app.t-a.pf, …{ … }`). */
function darkBlock(): Record<string, string> {
  const css = readFileSync(fileURLToPath(new URL("../../app/seker-bulut.css", import.meta.url)), "utf8");
  const body = /:root\[data-lp-theme=dark\] #sb-app\.t-a\.pf,#sb-app\.t-a\.pf\.dark\{([^}]*)\}/.exec(css)?.[1];
  if (!body) throw new Error("koyu tema bloğu bulunamadı");
  return Object.fromEntries(
    body
      .split(";")
      .map((d) => d.trim())
      .filter((d) => d.startsWith("--"))
      .map((d) => [d.slice(0, d.indexOf(":")), d.slice(d.indexOf(":") + 1)]),
  );
}

const dark = themeTokens(true);

/** `color-mix(in srgb,var(--X) N%,#HEX)` ifadesini hesaplar (yalnızca bu bloktaki biçim). */
function evaluate(value: string): string {
  if (/^#[0-9A-Fa-f]{6}$/.test(value)) return value.toUpperCase();
  const m = /^color-mix\(in srgb,var\(--(brand|danger)\) ([\d.]+)%,(#[0-9A-Fa-f]{3,6})\)$/.exec(value);
  if (!m) throw new Error(`hesaplanamadı: ${value}`);
  const base = m[3].length === 4 ? `#${[...m[3].slice(1)].map((c) => c + c).join("")}` : m[3];
  return mix(m[1] === "brand" ? dark.brand : dark.danger, Number(m[2]) / 100, base);
}

describe("Platform Yönetimi koyu teması", () => {
  const block = darkBlock();

  it("renkler uygulamanın SekerBulut.forBrand(dark) değerleriyle aynı", () => {
    expect(evaluate(block["--bg"])).toBe(dark.bg);
    expect(evaluate(block["--surface"])).toBe(dark.surface);
    expect(evaluate(block["--surface2"])).toBe(dark.surface2);
    expect(evaluate(block["--line"])).toBe(dark.line);
    expect(evaluate(block["--ink"])).toBe(dark.ink);
    expect(evaluate(block["--muted"])).toBe(dark.muted);
    expect(evaluate(block["--brand-ink"])).toBe(dark.brandInk);
    expect(evaluate(block["--danger-ink"])).toBe(dark.dangerInk);
  });

  it("yazı renkleri zemin, yüzey ve ikincil yüzeyde WCAG AA (4.5) karşılar", () => {
    for (const text of [dark.ink, dark.muted, dark.brandInk, dark.dangerInk]) {
      for (const background of [dark.bg, dark.surface, dark.surface2]) {
        expect(contrast(text, background), `${text} / ${background}`).toBeGreaterThanOrEqual(4.5);
      }
    }
    // Seçili tema düğmesi ve dolu düğmeler: marka üzerinde beyaz yazı.
    expect(contrast(dark.onBrand, dark.brand)).toBeGreaterThanOrEqual(4.5);
  });
});
