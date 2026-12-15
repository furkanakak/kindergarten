// Tanıtım sitesinin renk değişkenlerini (src/features/landing/landing-tokens.css) uygulamanın Şeker Bulut renklerinden
// üretir. Kaynak: src/lib/seker-bulut-tokens.ts. Çalıştırma: npm run tokens:generate (Node 22.18+ TypeScript'i doğrudan okur).
import { writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { landingTokensCss } from "../src/lib/seker-bulut-tokens.ts";

const out = fileURLToPath(new URL("../src/features/landing/landing-tokens.css", import.meta.url));
writeFileSync(out, landingTokensCss());
console.log(`Yazıldı: ${out}`);
