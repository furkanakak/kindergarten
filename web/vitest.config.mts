import { fileURLToPath } from "node:url";
import { defineConfig } from "vitest/config";

/**
 * Saf mantık testleri (*.test.ts) Node ortamında, bileşen testleri (*.test.tsx) jsdom'da çalışır.
 * Bileşen testleri Testing Library ile kullanıcının gördüğüne (rol, etiket, metin) bakar; sınıf adlarına değil.
 */
export default defineConfig({
  resolve: { alias: { "@": fileURLToPath(new URL("./src", import.meta.url)) } },
  test: {
    projects: [
      {
        extends: true,
        test: { name: "unit", environment: "node", include: ["src/**/*.test.ts", "scripts/**/*.test.mjs"] },
      },
      {
        extends: true,
        test: { name: "dom", environment: "jsdom", include: ["src/**/*.test.tsx"], setupFiles: ["./src/test/setup-dom.ts"] },
      },
    ],
  },
});
