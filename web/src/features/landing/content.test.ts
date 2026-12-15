import { describe, expect, it } from "vitest";
import { publicPages } from "@/lib/seo";
import { isActiveLink, legacyAnchors, navLinks } from "./content";

describe("menü", () => {
  it("her öğe ayrı bir sayfaya gider, sayfa içi (#) bağlantı yoktur", () => {
    expect(navLinks.map((l) => l.href)).toEqual(["/ozellikler", "/ekranlar", "/blog", "/sss", "/iletisim"]);
    for (const l of navLinks) {
      expect(l.href.startsWith("/"), l.href).toBe(true);
      expect(l.href, l.href).not.toContain("#");
      expect(publicPages, l.href).toContain(l.href);
    }
  });

  it("etkin öğe alt sayfaları da kapsar ama benzer adları kapsamaz", () => {
    expect(isActiveLink("/blog", "/blog")).toBe(true);
    expect(isActiveLink("/blog", "/blog/kreste-teslim-guvenligi")).toBe(true);
    expect(isActiveLink("/blog", "/blogger")).toBe(false);
    expect(isActiveLink("/sss", "/")).toBe(false);
    expect(isActiveLink("/sss", null)).toBe(false);
  });

  it("eski tek sayfa bağlantıları var olan sayfalara geçer", () => {
    for (const [hash, target] of Object.entries(legacyAnchors)) {
      expect(hash.startsWith("#"), hash).toBe(true);
      expect(publicPages, `${hash} → ${target}`).toContain(target.split("#")[0]);
    }
    expect(legacyAnchors["#iletisim"]).toBe("/iletisim");
    expect(legacyAnchors["#indir"]).toBeUndefined();
  });
});
