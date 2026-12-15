import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import { contrast, defaultOnPrimary, defaultPrimary, forBrandConstants, kotlinDark, kotlinLight, landingTokensCss, themeTokens } from "./seker-bulut-tokens";

/**
 * Web renkleri uygulamanınkinden ayrılamasın: Kotlin kaynaklarını okuyup buradaki sabitlerle karşılaştırır.
 * Uygulamada bir renk değişirse önce seker-bulut-tokens.ts, sonra `npm run tokens:generate`.
 */
const repo = (path: string) => readFileSync(fileURLToPath(new URL(`../../../${path}`, import.meta.url)), "utf8");
const sekerBulut = repo("composeApp/src/commonMain/kotlin/app/kres/app/ui/theme/SekerBulut.kt");
const branding = repo("shared/src/commonMain/kotlin/app/kres/shared/model/Branding.kt");

/** `val light = SekerBulutTokens(` ya da `val dark = light.copy(` bloğundaki `ad = Color(0xFFRRGGBB)` değerleri. */
function kotlinBlock(start: string): Record<string, string> {
  const from = sekerBulut.indexOf(start);
  expect(from, start).toBeGreaterThan(-1);
  const body = sekerBulut.slice(from, sekerBulut.indexOf("\n    )", from));
  return Object.fromEntries([...body.matchAll(/(\w+) = Color\(0xFF([0-9A-Fa-f]{6})\)/g)].map((m) => [m[1], `#${m[2].toUpperCase()}`]));
}

describe("Şeker Bulut renkleri uygulamayla aynı", () => {
  it("açık tema (SekerBulut.light)", () => {
    expect(kotlinLight).toEqual(kotlinBlock("val light = SekerBulutTokens("));
  });

  it("koyu tema (SekerBulut.dark)", () => {
    expect(kotlinDark).toEqual(kotlinBlock("val dark = light.copy("));
  });

  it("forBrand sabitleri ve karışım oranları", () => {
    const fn = sekerBulut.slice(sekerBulut.indexOf("fun forBrand"), sekerBulut.indexOf("val defaultBrand"));
    const k = forBrandConstants;
    for (const [hex, label] of [[k.darkBase, "base"], [k.darkCard, "card"]] as const) {
      expect(fn, label).toContain(`val ${label} = Color(0xFF${hex.slice(1)})`);
    }
    for (const line of [
      "bg = mix(brand, 0.06f, base)",
      "surface = mix(brand, 0.05f, card)",
      "surface2 = mix(brand, 0.12f, card)",
      "line = mix(brand, 0.20f, card)",
      `muted = mix(brand, 0.20f, Color(0xFF${k.darkMutedBase.slice(1)}))`,
      "bg = mix(brand, 0.05f, Color.White)",
      "surface = Color.White",
      "surface2 = mix(brand, 0.09f, Color.White)",
      "line = mix(brand, 0.18f, Color.White)",
      `ink = Color(0xFF${k.lightInk.slice(1)})`,
      `muted = mix(brand, 0.18f, Color(0xFF${k.lightMutedBase.slice(1)}))`,
    ]) {
      expect(fn, line).toContain(line);
    }
    expect(sekerBulut).toContain(`mix(tint, 0.45f, Color(0xFF${k.shadowBase.slice(1)}))`);
    expect(sekerBulut).toContain("val ink: Color = if (tokens.dark) mix(brand, 0.55f, Color.White) else mix(brand, 0.72f, Color.Black)");
    expect(sekerBulut).toContain("val soft: Color = mix(brand, 0.15f, tokens.surface)");
  });

  it("ana renk varsayılan paletin (Orman yeşili) ana rengi", () => {
    const first = branding.match(/templates: List<PaletteTemplate> = listOf\(\s*PaletteTemplate\("(\w+)", "[^"]+", BrandPalette\("(#[0-9A-F]{6})", "(#[0-9A-F]{6})"/);
    expect(first?.[1]).toBe("orman");
    expect(defaultPrimary).toBe(first?.[2]);
    expect(defaultOnPrimary).toBe(first?.[3]);
  });

  it("üretilen landing-tokens.css güncel", () => {
    const css = readFileSync(fileURLToPath(new URL("../features/landing/landing-tokens.css", import.meta.url)), "utf8");
    expect(css.replace(/\r\n/g, "\n"), "npm run tokens:generate çalıştırın").toBe(landingTokensCss());
  });
});

describe("okunurluk (WCAG AA 4.5)", () => {
  for (const dark of [false, true]) {
    const t = themeTokens(dark);
    const name = dark ? "koyu" : "açık";
    it(`${name} tema: yazı renkleri zeminlerde okunur`, () => {
      const pairs: [string, string, string, string][] = [];
      for (const fg of ["ink", "muted", "brandInk", "okInk", "dangerInk"] as const) {
        for (const bg of ["bg", "surface", "surface2"] as const) pairs.push([fg, bg, t[fg], t[bg]]);
      }
      pairs.push(["onBrand", "brand", t.onBrand, t.brand], ["white", "deep", "#FFFFFF", t.deepShadow], ["brandInk", "brandSoft", t.brandInk, t.brandSoft]);
      for (const [fg, bg, a, b] of pairs) expect(contrast(a, b), `${fg} / ${bg}`).toBeGreaterThanOrEqual(4.5);
    });
  }

  it("açık tema değerleri hesaplanır (örnek)", () => {
    expect(themeTokens(false).brand).toBe("#2F7D6D");
    expect(themeTokens(false).surface).toBe("#FFFFFF");
    expect(themeTokens(true).ink).toBe("#F7F0FF");
  });
});
