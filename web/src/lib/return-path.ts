/** Girişten sonra dönülecek adres. Yalnızca bu sitedeki bir yola izin verilir (açık yönlendirme olmasın). */
export function safeReturnPath(value: string | null): string {
  if (!value || !value.startsWith("/") || value.startsWith("//") || value.startsWith("/\\")) return "/";
  return value;
}
