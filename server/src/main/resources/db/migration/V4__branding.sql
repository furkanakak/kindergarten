-- Kurum markası: kuruma özel giriş adresi için kısa ad, renk paleti ve sürüm.
-- brand_color ana renk olarak kalır (palette.primary ile aynı tutulur); palet yoksa ondan türetilir.
ALTER TABLE organizations ADD COLUMN slug TEXT;
ALTER TABLE organizations ADD COLUMN palette_id TEXT;
ALTER TABLE organizations ADD COLUMN brand_palette TEXT;
ALTER TABLE organizations ADD COLUMN brand_version INTEGER NOT NULL DEFAULT 1;

CREATE UNIQUE INDEX organizations_slug_key ON organizations (slug) WHERE slug IS NOT NULL;
