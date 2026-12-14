import { describe, expect, it } from "vitest";
import { countryByIso, countryForTimeZone, flagOf, formatNational, internationalPhone, isValidPhone, languageFlag, parsePhone, searchCountries } from "./phone";

const tr = countryByIso("TR")!;
const de = countryByIso("DE")!;

describe("telefon numarası", () => {
  it("ülkeye göre gruplar, tanımsız ülkede üçerli", () => {
    expect(formatNational(tr, "5321112233")).toBe("532 111 22 33");
    expect(formatNational(de, "15123456789")).toBe("151 2345 6789");
    expect(formatNational(countryByIso("AL")!, "612345678")).toBe("612 345 678");
  });

  it("uzunluğu ve Türkiye'de cep numarasını denetler, baştaki 0'ı atar", () => {
    expect(isValidPhone(tr, "0532 111 22 33")).toBe(true);
    expect(isValidPhone(tr, "0212 111 22 33")).toBe(false);
    expect(isValidPhone(de, "0151 2345 6789")).toBe(true);
    expect(internationalPhone(tr, "05321112233")).toBe("+90 532 111 22 33");
    expect(internationalPhone(de, "12")).toBeNull();
  });

  it("kayıtlı numarayı ayırır, varsayılan ülkeyi saat diliminden bulur", () => {
    expect(parsePhone("+905321112233")).toEqual({ country: tr, national: "5321112233" });
    expect(parsePhone("+49 151 2345 6789").country.iso).toBe("DE");
    expect(countryForTimeZone("Europe/Berlin").iso).toBe("DE");
    expect(countryForTimeZone("Mars/Base").iso).toBe("TR");
  });

  it("ülkeyi adla ya da kodla arar; bayraklar", () => {
    expect(searchCountries("alman").map((x) => x.iso)).toEqual(["DE"]);
    expect(searchCountries("+49").map((x) => x.iso)).toContain("DE");
    expect(flagOf("TR")).toBe("🇹🇷");
    expect(languageFlag("en")).toBe(flagOf("GB"));
    expect(languageFlag("en-US")).toBe(flagOf("US"));
  });
});
