/**
 * Girişten sonra dönülecek adres. Yalnızca bu sitedeki bir yola izin verilir (açık yönlendirme olmasın).
 * [home] verilirse adres onun altında olmalıdır (ör. Platform Yönetimi girişi kurum sayfasına dönmez).
 */
export function safeReturnPath(value: string | null, home = "/"): string {
  if (!value || !value.startsWith("/") || value.startsWith("//") || value.startsWith("/\\")) return home;
  if (home !== "/" && value !== home && !value.startsWith(`${home}/`)) return home;
  return value;
}
