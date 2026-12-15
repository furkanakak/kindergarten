/**
 * Sitenin açık / koyu teması (uygulamadaki "Tema" ayarı gibi: Sistem, Açık, Koyu): tanıtım sitesi ve Platform Yönetimi.
 *
 * Tek tercih vardır: kişi temayı bir kez seçer, tanıtım sitesi de Platform Yönetimi paneli de ona uyar (anahtar
 * geçmişle uyum için `lp-theme` olarak kalır). Seçim `localStorage`'da durur; "Sistem" (ya da hiç seçim yoksa)
 * `prefers-color-scheme` izlenir ve sistem teması değişince sayfa da değişir. Sonuç `<html data-lp-theme="light|dark">`
 * olarak yazılır; bunu landing.css (`.lp`) ve seker-bulut.css'teki panel kuralları (`#sb-app.pf`) okur. Uygulama
 * ekranları ((app) rotaları) bu özniteliğe bakmaz, açık kalır. Sayfa boyanmadan önce aynı işi `<head>` içindeki küçük
 * betik ([themeScript]) yapar, böylece koyu temada beyaz parlama olmaz.
 */
export type ThemeChoice = "system" | "light" | "dark";
export type ResolvedTheme = "light" | "dark";

export const THEME_STORAGE_KEY = "lp-theme";
export const THEME_ATTRIBUTE = "data-lp-theme";
/** Aynı sayfadaki tema düğmelerini (üst menü ve mobil menü) eşitleyen olay. */
export const THEME_EVENT = "lp-theme-change";
const DARK_QUERY = "(prefers-color-scheme: dark)";

export const themeChoices: { value: ThemeChoice; label: string }[] = [
  { value: "system", label: "Sistem" },
  { value: "light", label: "Açık" },
  { value: "dark", label: "Koyu" },
];

/** Saklanan değeri okur; tanınmayan ya da boş değer "system" sayılır. */
export function parseChoice(value: string | null | undefined): ThemeChoice {
  return value === "light" || value === "dark" ? value : "system";
}

export function resolveTheme(choice: ThemeChoice, systemDark: boolean): ResolvedTheme {
  if (choice === "system") return systemDark ? "dark" : "light";
  return choice;
}

function storage(): Storage | null {
  try {
    return window.localStorage;
  } catch {
    return null; // Gizli pencere ya da kapalı depolama: seçim yalnızca bu sayfada geçerli olur.
  }
}

export function readChoice(): ThemeChoice {
  try {
    return parseChoice(storage()?.getItem(THEME_STORAGE_KEY));
  } catch {
    return "system";
  }
}

function systemDark(): boolean {
  return typeof window.matchMedia === "function" && window.matchMedia(DARK_QUERY).matches;
}

/** Seçimi sayfaya uygular (öznitelik). */
export function applyChoice(choice: ThemeChoice) {
  document.documentElement.setAttribute(THEME_ATTRIBUTE, resolveTheme(choice, systemDark()));
}

/** Seçimi saklar, uygular ve sayfadaki diğer tema düğmelerine bildirir. */
export function setChoice(choice: ThemeChoice) {
  try {
    const s = storage();
    if (choice === "system") s?.removeItem(THEME_STORAGE_KEY);
    else s?.setItem(THEME_STORAGE_KEY, choice);
  } catch {
    // Depolama yazılamadı: tema yine bu sayfada uygulanır.
  }
  applyChoice(choice);
  window.dispatchEvent(new Event(THEME_EVENT));
}

/** Tema seçimi değişince (bu sekmede, başka sekmede ya da sistem temasında) haber verir. */
export function subscribeChoice(onChange: () => void): () => void {
  const onStorage = (e: StorageEvent) => {
    if (e.key === THEME_STORAGE_KEY || e.key === null) {
      applyChoice(readChoice());
      onChange();
    }
  };
  window.addEventListener(THEME_EVENT, onChange);
  window.addEventListener("storage", onStorage);
  return () => {
    window.removeEventListener(THEME_EVENT, onChange);
    window.removeEventListener("storage", onStorage);
  };
}

/** Şu an geçerli tema (seçim + sistem teması). */
export function readResolved(): ResolvedTheme {
  return resolveTheme(readChoice(), systemDark());
}

/** Geçerli tema değişince haber verir: seçim değişince ya da "Sistem" seçiliyken sistem teması değişince. */
export function subscribeResolved(onChange: () => void): () => void {
  const unsubscribe = subscribeChoice(onChange);
  const query = typeof window.matchMedia === "function" ? window.matchMedia(DARK_QUERY) : null;
  query?.addEventListener?.("change", onChange);
  return () => {
    unsubscribe();
    query?.removeEventListener?.("change", onChange);
  };
}

/**
 * `<head>` içinde, sayfa boyanmadan önce çalışan betik. Kütüphane yüklemez, hata verirse sessizce açık temada kalır.
 * Sistem teması değişince ve seçim "Sistem" ise özniteliği günceller (tema düğmesi olmayan sayfalarda da).
 */
export const themeScript = `(function(){try{var d=document.documentElement,k=${JSON.stringify(THEME_STORAGE_KEY)},a=${JSON.stringify(THEME_ATTRIBUTE)},m=window.matchMedia&&window.matchMedia(${JSON.stringify(DARK_QUERY)});function c(){var v=null;try{v=localStorage.getItem(k)}catch(e){}return v==="light"||v==="dark"?v:"system"}function r(){var v=c();d.setAttribute(a,v==="system"?(m&&m.matches?"dark":"light"):v)}r();if(m){var f=function(){if(c()==="system")r()};m.addEventListener?m.addEventListener("change",f):m.addListener&&m.addListener(f)}}catch(e){}})();`;
