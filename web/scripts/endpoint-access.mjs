/**
 * Sunucunun OpenAPI şemasından uç nokta erişim kurallarını ve enum etiketlerini çıkarır.
 *
 * Ktor, `shared/.../Api.kt` ve `PlatformApi.kt` içindeki kuralları makine okunur alanlara yazar:
 *   x-realm (organization | platform), x-kres-roles, x-kres-permission, x-kres-feature, x-kres-module, x-kres-platform-roles
 * Alan yoksa o kısıt yoktur. Kurallar arayüzde yalnızca ekran/düğme göstermek için kullanılır; asıl denetim sunucudadır.
 * Bilinmeyen bir değer görürsek sessizce yok saymak yerine hata veririz: sözleşme değişmiş demektir.
 */

const REALMS = ["organization", "platform"];

/** Şemadaki her uç nokta için `"METOT /yol"` anahtarlı kural tablosu. */
export function buildAccessTable(openapi) {
  const schemas = openapi.components.schemas;
  const allowed = {
    roles: schemas.Role.enum,
    permissions: schemas.Permission.enum,
    features: schemas.Feature.enum,
    modules: schemas.StaffModule.enum,
    platformRoles: schemas.PlatformRole.enum,
  };
  const table = {};
  for (const [path, operations] of Object.entries(openapi.paths)) {
    for (const [method, operation] of Object.entries(operations)) {
      const key = `${method.toUpperCase()} ${path}`;
      table[key] = ruleOf(operation, allowed, key);
    }
  }
  return table;
}

function ruleOf(operation, allowed, key) {
  const realm = operation["x-realm"] ?? "organization";
  expectOneOf(realm, REALMS, key);
  return {
    authenticated: Array.isArray(operation.security) && operation.security.length > 0,
    realm,
    roles: listOf(operation["x-kres-roles"], allowed.roles, key),
    permission: operation["x-kres-permission"] ? expectOneOf(operation["x-kres-permission"], allowed.permissions, key) : null,
    feature: operation["x-kres-feature"] ? expectOneOf(operation["x-kres-feature"], allowed.features, key) : null,
    module: operation["x-kres-module"] ? expectOneOf(operation["x-kres-module"], allowed.modules, key) : null,
    platformRoles: listOf(operation["x-kres-platform-roles"], allowed.platformRoles, key),
  };
}

function listOf(values, allowed, key) {
  if (values === undefined) return null;
  if (!Array.isArray(values)) throw new Error(`${key}: liste bekleniyordu`);
  return values.map((v) => expectOneOf(v, allowed, key));
}

function expectOneOf(value, allowed, context) {
  if (!allowed.includes(value)) throw new Error(`${context} içinde bilinmeyen değer: ${value}`);
  return value;
}

/**
 * Her enum şemasının Türkçe etiketleri (x-enum-labels). Etiketi olmayan ya da değerleri eksik bir enum
 * görürsek hata veririz; sunucu da etiketsiz enum yayınlamaz.
 */
export function buildEnumLabels(openapi) {
  const labels = {};
  for (const [name, schema] of Object.entries(openapi.components.schemas)) {
    if (!Array.isArray(schema.enum)) continue;
    const map = schema["x-enum-labels"];
    if (!map) throw new Error(`${name} için x-enum-labels yok`);
    const missing = schema.enum.filter((v) => typeof map[v] !== "string");
    if (missing.length) throw new Error(`${name} etiketleri eksik: ${missing.join(", ")}`);
    labels[name] = Object.fromEntries(schema.enum.map((v) => [v, map[v]]));
  }
  return labels;
}
