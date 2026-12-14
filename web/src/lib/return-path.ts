/**
 * Girişten sonra dönülecek adres. Yalnızca bu sitedeki bir yola izin verilir (açık yönlendirme olmasın).
 * [home] verilirse adres onun altında olmalıdır (ör. Platform Yönetimi girişi kurum sayfasına dönmez).
 */
export function safeReturnPath(value: string | null, home = "/"): string {
  if (!value || !value.startsWith("/") || value.startsWith("//") || value.startsWith("/\\")) return home;
  if (home !== "/" && value !== home && !value.startsWith(`${home}/`)) return home;
  return value;
}

/**
 * Oturum düşünce gidilecek giriş adresi. Platform Yönetimi'nin kendi girişi vardır; kurum girişine gönderilirse
 * (kurum çerezi varken) kullanıcı başka bir alana düşer ya da yönlendirme döngüsüne girer.
 */
export function loginPathFor(pathname: string): string {
  const platform = pathname === "/platform" || pathname.startsWith("/platform/");
  const login = platform ? "/platform/giris" : "/giris";
  // Birden çok istek aynı anda 401 alırsa ikincisi giriş ekranındayken gelir; dönüş adresi giriş olmasın.
  return pathname === login ? login : `${login}?donus=${encodeURIComponent(pathname)}`;
}
