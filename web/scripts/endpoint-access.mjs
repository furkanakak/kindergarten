/**
 * Sunucunun OpenAPI şemasındaki uç nokta açıklamalarından erişim kurallarını çıkarır.
 *
 * Ktor, `shared/.../Api.kt` içindeki rol, izin ve modül tanımlarını açıklamaya şu biçimde yazar:
 *   "Roller: ADMIN, TEACHER · İzin: FEES · Modül: ATTENDANCE"
 * Bu kurallar arayüzde yalnızca ekran/düğme göstermek için kullanılır; asıl denetim sunucudadır.
 * Tanımadığımız bir parça görürsek sessizce yok saymak yerine hata veririz: sözleşme değişmiş demektir.
 */

const KNOWN_NOTES = new Set(["KVKK onayı beklenirken de çağrılabilir"]);

/** @returns {{ roles: string[] | null, permission: string | null, feature: string | null }} */
export function parseAccessNotes(description, { roles, permissions, features }) {
  const rule = { roles: null, permission: null, feature: null };
  if (!description) return rule;

  for (const part of description.split("·").map((p) => p.trim()).filter(Boolean)) {
    const [label, value] = part.split(":").map((p) => p.trim());
    if (label === "Roller" && value) {
      rule.roles = value.split(",").map((r) => expectOneOf(r.trim(), roles, part));
    } else if (label === "İzin" && value) {
      rule.permission = expectOneOf(value, permissions, part);
    } else if (label === "Modül" && value) {
      rule.feature = expectOneOf(value, features, part);
    } else if (!KNOWN_NOTES.has(part)) {
      throw new Error(`Tanınmayan uç nokta notu: "${part}"`);
    }
  }
  return rule;
}

function expectOneOf(value, allowed, context) {
  if (!allowed.includes(value)) throw new Error(`"${context}" içinde bilinmeyen değer: ${value}`);
  return value;
}

/** Şemadaki her uç nokta için `"METOT /yol"` anahtarlı kural tablosu. */
export function buildAccessTable(openapi) {
  const schemas = openapi.components.schemas;
  const enums = {
    roles: schemas.Role.enum,
    permissions: schemas.Permission.enum,
    features: schemas.Feature.enum,
  };
  const table = {};
  for (const [path, operations] of Object.entries(openapi.paths)) {
    for (const [method, operation] of Object.entries(operations)) {
      const key = `${method.toUpperCase()} ${path}`;
      table[key] = {
        authenticated: Array.isArray(operation.security) && operation.security.length > 0,
        ...parseAccessNotes(operation.description, enums),
      };
    }
  }
  return table;
}
