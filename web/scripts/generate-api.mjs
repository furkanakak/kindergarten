/**
 * `npm run api:generate`: web istemcisinin sunucu sözleşmesinden ürettiği her şey.
 *
 *   1. src/api/schema.ts            → tipler ve enum değerleri (openapi-typescript)
 *   2. src/api/access.generated.ts  → uç nokta başına rol / izin / modül kuralları (kurum ve platform)
 *   3. src/api/labels.generated.ts  → enum'ların Türkçe etiketleri (x-enum-labels)
 *
 * Kaynak: ../api/openapi.json (Ktor `:server:exportOpenApi` ile üretir). Üretilen dosyalar elle düzenlenmez.
 */
import { execFileSync } from "node:child_process";
import { readFileSync, writeFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { buildAccessTable, buildEnumLabels } from "./endpoint-access.mjs";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const contract = resolve(root, "../api/openapi.json");

execFileSync(
  process.execPath,
  [
    resolve(root, "node_modules/openapi-typescript/bin/cli.js"),
    contract,
    "--output", resolve(root, "src/api/schema.ts"),
    "--enum-values", "--root-types", "--root-types-no-schema-prefix",
  ],
  { stdio: "inherit" },
);

const openapi = JSON.parse(readFileSync(contract, "utf8"));
const table = buildAccessTable(openapi);
const lines = Object.entries(table).map(([key, rule]) => `  ${JSON.stringify(key)}: ${JSON.stringify(rule)},`);
writeFileSync(
  resolve(root, "src/api/access.generated.ts"),
  `/**
 * Bu dosya scripts/generate-api.mjs tarafından ../api/openapi.json'dan üretilir. Elle düzenlenmez.
 * Arayüz bu tabloyu yalnızca neyin gösterileceğine karar vermek için kullanır; yetkiyi sunucu denetler.
 */
import type { Feature, Permission, PlatformRole, Role, StaffModule } from "./schema";

export interface EndpointRule {
  authenticated: boolean;
  /** organization: Veli Uygulaması ve Kurum Paneli oturumu; platform: Platform Yönetimi oturumu. */
  realm: "organization" | "platform";
  roles: readonly Role[] | null;
  permission: Permission | null;
  feature: Feature | null;
  /** Personelin bu uç nokta için açık olması gereken modülü (veliye uygulanmaz). */
  module: StaffModule | null;
  platformRoles: readonly PlatformRole[] | null;
}

export const endpointAccess = {
${lines.join("\n")}
} as const satisfies Record<string, EndpointRule>;

export type Endpoint = keyof typeof endpointAccess;
`,
);
console.log("✓ src/api/access.generated.ts");

const labels = buildEnumLabels(openapi);
const labelLines = Object.entries(labels).map(([name, map]) => `  ${name}: ${JSON.stringify(map)},`);
writeFileSync(
  resolve(root, "src/api/labels.generated.ts"),
  `/**
 * Bu dosya scripts/generate-api.mjs tarafından ../api/openapi.json'dan (x-enum-labels) üretilir. Elle düzenlenmez.
 * Etiketlerin kaynağı shared/.../model/ altındaki enum'ların \`title\` alanıdır.
 */
import type * as S from "./schema";

export const enumLabels = {
${labelLines.join("\n")}
} as const satisfies { ${Object.keys(labels).map((n) => `${n}: Record<S.${n}, string>`).join("; ")} };
`,
);
console.log("✓ src/api/labels.generated.ts");
