/**
 * Telefon numarası girişi: ülke kodu, ülkeye göre gruplama ve doğrulama. Ürün yurt dışında da satıldığı için hiçbir
 * yerde belirli bir ülkenin örneği yazılmaz; varsayılan ülke kurumun saat diliminden çıkarılır, bilinmiyorsa Türkiye.
 * Sunucu numarayı uluslararası biçimde alır ("+49 151 2345 6789"). Uygulamadaki eşi: shared PhoneNumbers.kt (aynı tablo).
 */
export interface PhoneCountry {
  iso: string;
  dial: string;
  name: string;
  /** Ulusal numaranın grupları; boşsa üçerli. */
  groups: number[];
  min: number;
  max: number;
  /** Doluysa numara bu hanelerden biriyle başlamalı (Türkiye: yalnızca cep). */
  mobileStart?: string;
}

const c = (iso: string, dial: string, name: string, groups: number[] = [], min = 6, max = 12, mobileStart?: string): PhoneCountry => ({
  iso,
  dial,
  name,
  groups,
  min,
  max,
  mobileStart,
});

export const phoneCountries: PhoneCountry[] = [
  c("TR", "90", "Türkiye", [3, 3, 2, 2], 10, 10, "5"),
  c("DE", "49", "Almanya", [3, 4, 4], 10, 11),
  c("NL", "31", "Hollanda", [1, 4, 4], 9, 9),
  c("AT", "43", "Avusturya", [3, 4, 4], 10, 13),
  c("CH", "41", "İsviçre", [2, 3, 2, 2], 9, 9),
  c("FR", "33", "Fransa", [1, 2, 2, 2, 2], 9, 9),
  c("BE", "32", "Belçika", [3, 2, 2, 2], 9, 9),
  c("GB", "44", "Birleşik Krallık", [4, 6], 10, 10),
  c("IE", "353", "İrlanda", [2, 3, 4], 9, 9),
  c("DK", "45", "Danimarka", [2, 2, 2, 2], 8, 8),
  c("SE", "46", "İsveç", [2, 3, 2, 2], 9, 9),
  c("NO", "47", "Norveç", [3, 2, 3], 8, 8),
  c("IT", "39", "İtalya", [3, 3, 4], 9, 10),
  c("ES", "34", "İspanya", [3, 3, 3], 9, 9),
  c("GR", "30", "Yunanistan", [3, 3, 4], 10, 10),
  c("BG", "359", "Bulgaristan", [2, 3, 4], 9, 9),
  c("CY", "357", "Kıbrıs", [2, 6], 8, 8),
  c("AZ", "994", "Azerbaycan", [2, 3, 2, 2], 9, 9),
  c("GE", "995", "Gürcistan", [3, 3, 3], 9, 9),
  c("KZ", "7", "Kazakistan", [3, 3, 2, 2], 10, 10),
  c("RU", "7", "Rusya", [3, 3, 2, 2], 10, 10),
  c("UA", "380", "Ukrayna", [2, 3, 2, 2], 9, 9),
  c("UZ", "998", "Özbekistan", [2, 3, 2, 2], 9, 9),
  c("TM", "993", "Türkmenistan", [2, 6], 8, 8),
  c("KG", "996", "Kırgızistan", [3, 3, 3], 9, 9),
  c("AE", "971", "Birleşik Arap Emirlikleri", [2, 3, 4], 9, 9),
  c("SA", "966", "Suudi Arabistan", [2, 3, 4], 9, 9),
  c("QA", "974", "Katar", [4, 4], 8, 8),
  c("KW", "965", "Kuveyt", [4, 4], 8, 8),
  c("IQ", "964", "Irak", [3, 3, 4], 10, 10),
  c("EG", "20", "Mısır", [3, 3, 4], 10, 10),
  c("US", "1", "Amerika Birleşik Devletleri", [3, 3, 4], 10, 10),
  c("CA", "1", "Kanada", [3, 3, 4], 10, 10),
  c("AU", "61", "Avustralya", [3, 3, 3], 9, 9),
  c("PL", "48", "Polonya", [3, 3, 3], 9, 9),
  c("RO", "40", "Romanya", [3, 3, 3], 9, 9),
  c("MK", "389", "Kuzey Makedonya"),
  c("BA", "387", "Bosna-Hersek"),
  c("AL", "355", "Arnavutluk"),
  c("XK", "383", "Kosova"),
  c("LB", "961", "Lübnan"),
  c("JO", "962", "Ürdün"),
  c("IL", "972", "İsrail"),
  c("IR", "98", "İran"),
  c("PK", "92", "Pakistan"),
  c("IN", "91", "Hindistan"),
];

export const defaultPhoneCountry = phoneCountries[0];

export function countryByIso(iso: string | null | undefined): PhoneCountry | undefined {
  return phoneCountries.find((x) => x.iso === iso?.toUpperCase());
}

/** Bayrak emojisi: ISO harfleri bölgesel gösterge harflerine çevrilir ("TR" → 🇹🇷). */
export function flagOf(iso: string): string {
  if (!/^[A-Za-z]{2}$/.test(iso)) return "";
  return String.fromCodePoint(...[...iso.toUpperCase()].map((ch) => 0x1f1e6 + ch.charCodeAt(0) - 65));
}

const zoneCountry: Record<string, string> = {
  "Europe/Istanbul": "TR",
  "Asia/Istanbul": "TR",
  "Europe/Berlin": "DE",
  "Europe/Amsterdam": "NL",
  "Europe/Vienna": "AT",
  "Europe/Zurich": "CH",
  "Europe/Paris": "FR",
  "Europe/Brussels": "BE",
  "Europe/London": "GB",
  "Europe/Dublin": "IE",
  "Europe/Copenhagen": "DK",
  "Europe/Stockholm": "SE",
  "Europe/Oslo": "NO",
  "Europe/Rome": "IT",
  "Europe/Madrid": "ES",
  "Europe/Athens": "GR",
  "Europe/Sofia": "BG",
  "Asia/Nicosia": "CY",
  "Europe/Nicosia": "CY",
  "Asia/Baku": "AZ",
  "Asia/Tbilisi": "GE",
  "Asia/Almaty": "KZ",
  "Europe/Moscow": "RU",
  "Europe/Kiev": "UA",
  "Europe/Kyiv": "UA",
  "Asia/Tashkent": "UZ",
  "Asia/Ashgabat": "TM",
  "Asia/Bishkek": "KG",
  "Asia/Dubai": "AE",
  "Asia/Riyadh": "SA",
  "Asia/Qatar": "QA",
  "Asia/Kuwait": "KW",
  "Asia/Baghdad": "IQ",
  "Africa/Cairo": "EG",
  "Europe/Warsaw": "PL",
  "Europe/Bucharest": "RO",
  "Europe/Skopje": "MK",
  "Europe/Sarajevo": "BA",
  "Europe/Tirane": "AL",
};

/** Kurumun saat diliminden ülke; bilinmiyorsa Türkiye. */
export function countryForTimeZone(timeZone: string | null | undefined): PhoneCountry {
  if (!timeZone) return defaultPhoneCountry;
  const iso =
    zoneCountry[timeZone] ??
    (timeZone.startsWith("America/Toronto") || timeZone.startsWith("America/Vancouver")
      ? "CA"
      : timeZone.startsWith("America/")
        ? "US"
        : timeZone.startsWith("Australia/")
          ? "AU"
          : undefined);
  return countryByIso(iso) ?? defaultPhoneCountry;
}

const digitsOf = (text: string) => text.replace(/\D/g, "");

/** Ulusal numaranın haneleri; başta yazılan ülke içi "0" atılır (İtalya hariç). */
export function nationalDigits(country: PhoneCountry, input: string): string {
  const d = digitsOf(input);
  return country.iso !== "IT" && d.startsWith("0") ? d.slice(1) : d;
}

/** Ülkenin gruplamasıyla boşluklu yazım; tanımsızsa üçerli. */
export function formatNational(country: PhoneCountry, input: string): string {
  const d = digitsOf(input).slice(0, 15);
  if (!d) return "";
  const groups = country.groups.length ? country.groups : [3, 3, 3, 3, 3];
  const parts: string[] = [];
  let rest = d;
  groups.forEach((size, i) => {
    if (!rest) return;
    const take = i === groups.length - 1 ? rest.length : size;
    parts.push(rest.slice(0, take));
    rest = rest.slice(take);
  });
  if (rest) parts.push(rest);
  return parts.join(" ");
}

export function isValidPhone(country: PhoneCountry, input: string): boolean {
  const d = nationalDigits(country, input);
  if (d.length < country.min || d.length > country.max) return false;
  return !country.mobileStart || country.mobileStart.includes(d[0]);
}

/** Sunucuya giden biçim ("+90 532 111 22 33"); geçersizse null. */
export function internationalPhone(country: PhoneCountry, input: string): string | null {
  return isValidPhone(country, input) ? `+${country.dial} ${formatNational(country, nationalDigits(country, input))}` : null;
}

/** Kayıtlı numarayı ("+905321112233") ülke ve ulusal kısma ayırır. */
export function parsePhone(phone: string | null | undefined, fallback: PhoneCountry = defaultPhoneCountry): { country: PhoneCountry; national: string } {
  const raw = (phone ?? "").trim();
  if (!raw.startsWith("+") && !raw.startsWith("00")) return { country: fallback, national: nationalDigits(fallback, raw) };
  const d = raw.startsWith("00") ? digitsOf(raw).slice(2) : digitsOf(raw);
  const match = phoneCountries.filter((x) => d.startsWith(x.dial)).sort((a, b) => b.dial.length - a.dial.length)[0];
  if (!match) return { country: fallback, national: d };
  const country = fallback.dial === match.dial ? fallback : match;
  return { country, national: d.slice(country.dial.length) };
}

/** Ülke araması: ad, ISO kodu ya da ülke kodu. */
export function searchCountries(query: string): PhoneCountry[] {
  const q = query.trim().toLocaleLowerCase("tr-TR").replace(/^\+/, "");
  const all = [...phoneCountries].sort((a, b) => a.name.localeCompare(b.name, "tr"));
  if (!q) return all;
  return all.filter((x) => x.name.toLocaleLowerCase("tr-TR").includes(q) || x.iso.toLowerCase() === q || x.dial.startsWith(q));
}

/** Dil kodundan bayrak: bölge yazılıysa ("en-US") o, değilse dilin en bilinen ülkesi. */
export function languageFlag(code: string): string {
  const [lang, region] = code.replace("_", "-").split("-");
  if (region?.length === 2) return flagOf(region);
  const map: Record<string, string> = {
    tr: "TR", en: "GB", de: "DE", fr: "FR", nl: "NL", ar: "SA", ru: "RU", az: "AZ", es: "ES", it: "IT", uk: "UA", kk: "KZ",
    fa: "IR", el: "GR", bg: "BG", ka: "GE", uz: "UZ", ky: "KG", tk: "TM", pl: "PL", ro: "RO", sv: "SE", da: "DK", nb: "NO",
    no: "NO", nn: "NO", pt: "PT", ja: "JP", zh: "CN", ko: "KR", sq: "AL", bs: "BA", mk: "MK", ku: "IQ", hi: "IN", ur: "PK",
  };
  const iso = map[lang.toLowerCase()];
  return iso ? flagOf(iso) : "";
}
