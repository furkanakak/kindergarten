import "server-only";

/**
 * Web sunucusunun ayarları. Yalnızca sunucuda okunur; tarayıcıya gitmez.
 * Canlıda eksik ayarla açılmak yerine ilk istekte açık bir hata veririz.
 */
const isProduction = process.env.NODE_ENV === "production";

export function apiBaseUrl(): string {
  const value = process.env.API_BASE_URL?.trim();
  if (value) return value.replace(/\/+$/, "");
  if (isProduction) throw new Error("API_BASE_URL tanımlı değil (canlıda zorunlu)");
  return "http://localhost:8080";
}

/** Oturum çerezi canlıda yalnızca HTTPS üzerinden gönderilir. */
export const secureCookies = isProduction;
