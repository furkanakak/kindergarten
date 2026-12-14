package app.kres.shared.model

/**
 * Telefon numarası girişi: ülke kodu seçici, ülkeye göre gruplama ve doğrulama. Ürün yurt dışında da satıldığı
 * için hiçbir yerde Türkiye'ye özgü örnek yazılmaz; varsayılan ülke kurumun saat diliminden çıkarılır, bilinmiyorsa
 * Türkiye'dir. Sunucu numarayı uluslararası biçimde (+ülke kodu ve hane) alır (bkz. server SmsText.normalizeMobile).
 * Web'deki eşi: web/src/lib/phone.ts (aynı tablo).
 */
object PhoneNumbers {

    /**
     * Bir ülke: ISO kodu, ülke kodu (+ olmadan), adları, ulusal numaranın gruplanışı ve hane sınırları.
     * [groups] boşsa genel gruplama (üçerli) kullanılır. [mobileStart] doluysa numara bu hanelerden biriyle başlamalı.
     */
    data class Country(
        val iso: String,
        val dial: String,
        val nameTr: String,
        val nameEn: String,
        val groups: List<Int> = emptyList(),
        val minDigits: Int = 6,
        val maxDigits: Int = 12,
        val mobileStart: String = "",
    ) {
        val flag: String get() = flagOf(iso)
        fun name(locale: String): String = if (locale.lowercase().startsWith("tr")) nameTr else nameEn
    }

    val countries: List<Country> = listOf(
        Country("TR", "90", "Türkiye", "Türkiye", listOf(3, 3, 2, 2), 10, 10, mobileStart = "5"),
        Country("DE", "49", "Almanya", "Germany", listOf(3, 4, 4), 10, 11),
        Country("NL", "31", "Hollanda", "Netherlands", listOf(1, 4, 4), 9, 9),
        Country("AT", "43", "Avusturya", "Austria", listOf(3, 4, 4), 10, 13),
        Country("CH", "41", "İsviçre", "Switzerland", listOf(2, 3, 2, 2), 9, 9),
        Country("FR", "33", "Fransa", "France", listOf(1, 2, 2, 2, 2), 9, 9),
        Country("BE", "32", "Belçika", "Belgium", listOf(3, 2, 2, 2), 9, 9),
        Country("GB", "44", "Birleşik Krallık", "United Kingdom", listOf(4, 6), 10, 10),
        Country("IE", "353", "İrlanda", "Ireland", listOf(2, 3, 4), 9, 9),
        Country("DK", "45", "Danimarka", "Denmark", listOf(2, 2, 2, 2), 8, 8),
        Country("SE", "46", "İsveç", "Sweden", listOf(2, 3, 2, 2), 9, 9),
        Country("NO", "47", "Norveç", "Norway", listOf(3, 2, 3), 8, 8),
        Country("IT", "39", "İtalya", "Italy", listOf(3, 3, 4), 9, 10),
        Country("ES", "34", "İspanya", "Spain", listOf(3, 3, 3), 9, 9),
        Country("GR", "30", "Yunanistan", "Greece", listOf(3, 3, 4), 10, 10),
        Country("BG", "359", "Bulgaristan", "Bulgaria", listOf(2, 3, 4), 9, 9),
        Country("CY", "357", "Kıbrıs", "Cyprus", listOf(2, 6), 8, 8),
        Country("AZ", "994", "Azerbaycan", "Azerbaijan", listOf(2, 3, 2, 2), 9, 9),
        Country("GE", "995", "Gürcistan", "Georgia", listOf(3, 3, 3), 9, 9),
        Country("KZ", "7", "Kazakistan", "Kazakhstan", listOf(3, 3, 2, 2), 10, 10),
        Country("RU", "7", "Rusya", "Russia", listOf(3, 3, 2, 2), 10, 10),
        Country("UA", "380", "Ukrayna", "Ukraine", listOf(2, 3, 2, 2), 9, 9),
        Country("UZ", "998", "Özbekistan", "Uzbekistan", listOf(2, 3, 2, 2), 9, 9),
        Country("TM", "993", "Türkmenistan", "Turkmenistan", listOf(2, 6), 8, 8),
        Country("KG", "996", "Kırgızistan", "Kyrgyzstan", listOf(3, 3, 3), 9, 9),
        Country("AE", "971", "Birleşik Arap Emirlikleri", "United Arab Emirates", listOf(2, 3, 4), 9, 9),
        Country("SA", "966", "Suudi Arabistan", "Saudi Arabia", listOf(2, 3, 4), 9, 9),
        Country("QA", "974", "Katar", "Qatar", listOf(4, 4), 8, 8),
        Country("KW", "965", "Kuveyt", "Kuwait", listOf(4, 4), 8, 8),
        Country("IQ", "964", "Irak", "Iraq", listOf(3, 3, 4), 10, 10),
        Country("EG", "20", "Mısır", "Egypt", listOf(3, 3, 4), 10, 10),
        Country("US", "1", "Amerika Birleşik Devletleri", "United States", listOf(3, 3, 4), 10, 10),
        Country("CA", "1", "Kanada", "Canada", listOf(3, 3, 4), 10, 10),
        Country("AU", "61", "Avustralya", "Australia", listOf(3, 3, 3), 9, 9),
        Country("PL", "48", "Polonya", "Poland", listOf(3, 3, 3), 9, 9),
        Country("RO", "40", "Romanya", "Romania", listOf(3, 3, 3), 9, 9),
        Country("MK", "389", "Kuzey Makedonya", "North Macedonia"),
        Country("BA", "387", "Bosna-Hersek", "Bosnia and Herzegovina"),
        Country("AL", "355", "Arnavutluk", "Albania"),
        Country("XK", "383", "Kosova", "Kosovo"),
        Country("LB", "961", "Lübnan", "Lebanon"),
        Country("JO", "962", "Ürdün", "Jordan"),
        Country("IL", "972", "İsrail", "Israel"),
        Country("IR", "98", "İran", "Iran"),
        Country("PK", "92", "Pakistan", "Pakistan"),
        Country("IN", "91", "Hindistan", "India"),
    )

    val default: Country get() = countries.first()

    fun byIso(iso: String?): Country? = countries.firstOrNull { it.iso.equals(iso, ignoreCase = true) }

    /** Bayrak emojisi: ISO kodunun harfleri bölgesel gösterge harflerine çevrilir ("TR" → 🇹🇷). */
    fun flagOf(iso: String): String {
        if (iso.length != 2 || !iso.all { it.uppercaseChar() in 'A'..'Z' }) return ""
        return iso.uppercase().map { c -> "\uD83C" + (0xDDE6 + (c - 'A')).toChar() }.joinToString("")
    }

    /** Kurumun saat diliminden ülke; bilinmiyorsa [default] (Türkiye). */
    fun countryForTimeZone(timeZone: String?): Country {
        val iso = when (timeZone) {
            null, "" -> null
            "Europe/Istanbul", "Asia/Istanbul", "Turkey" -> "TR"
            "Europe/Berlin", "Europe/Busingen" -> "DE"
            "Europe/Amsterdam" -> "NL"
            "Europe/Vienna" -> "AT"
            "Europe/Zurich" -> "CH"
            "Europe/Paris" -> "FR"
            "Europe/Brussels" -> "BE"
            "Europe/London" -> "GB"
            "Europe/Dublin" -> "IE"
            "Europe/Copenhagen" -> "DK"
            "Europe/Stockholm" -> "SE"
            "Europe/Oslo" -> "NO"
            "Europe/Rome" -> "IT"
            "Europe/Madrid" -> "ES"
            "Europe/Athens" -> "GR"
            "Europe/Sofia" -> "BG"
            "Asia/Nicosia", "Europe/Nicosia", "Asia/Famagusta" -> "CY"
            "Asia/Baku" -> "AZ"
            "Asia/Tbilisi" -> "GE"
            "Asia/Almaty", "Asia/Qostanay", "Asia/Aqtobe", "Asia/Aqtau", "Asia/Atyrau", "Asia/Oral", "Asia/Qyzylorda" -> "KZ"
            "Europe/Moscow" -> "RU"
            "Europe/Kiev", "Europe/Kyiv" -> "UA"
            "Asia/Tashkent", "Asia/Samarkand" -> "UZ"
            "Asia/Ashgabat" -> "TM"
            "Asia/Bishkek" -> "KG"
            "Asia/Dubai" -> "AE"
            "Asia/Riyadh" -> "SA"
            "Asia/Qatar" -> "QA"
            "Asia/Kuwait" -> "KW"
            "Asia/Baghdad" -> "IQ"
            "Africa/Cairo" -> "EG"
            "Europe/Warsaw" -> "PL"
            "Europe/Bucharest" -> "RO"
            "Europe/Skopje" -> "MK"
            "Europe/Sarajevo" -> "BA"
            "Europe/Tirane" -> "AL"
            else -> when {
                timeZone.startsWith("America/Toronto") || timeZone.startsWith("America/Vancouver") -> "CA"
                timeZone.startsWith("America/") -> "US"
                timeZone.startsWith("Australia/") -> "AU"
                else -> null
            }
        }
        return byIso(iso) ?: default
    }

    /**
     * Kullanıcının yazdığı ulusal numaranın haneleri. Başta yazılan ülke içi "0" atılır (İtalya hariç: orada sabit
     * hatlar 0'la başlar).
     */
    fun nationalDigits(country: Country, input: String): String {
        val digits = input.filter(Char::isDigit)
        return if (country.iso != "IT" && digits.startsWith("0")) digits.drop(1) else digits
    }

    /** Ülkenin gruplamasıyla boşluklu yazım: TR "532 111 22 33", DE "151 2345 6789"; tanımsızsa üçerli. */
    fun format(country: Country, input: String): String {
        val digits = input.filter(Char::isDigit).take(15)
        if (digits.isEmpty()) return ""
        val groups = country.groups.ifEmpty { List(5) { 3 } }
        val parts = mutableListOf<String>()
        var rest = digits
        for ((index, size) in groups.withIndex()) {
            if (rest.isEmpty()) break
            val take = if (index == groups.lastIndex) rest.length else size
            parts += rest.take(take)
            rest = rest.drop(take)
        }
        if (rest.isNotEmpty()) parts += rest
        return parts.joinToString(" ")
    }

    fun isValid(country: Country, input: String): Boolean {
        val digits = nationalDigits(country, input)
        if (digits.length !in country.minDigits..country.maxDigits) return false
        return country.mobileStart.isEmpty() || digits.first() in country.mobileStart
    }

    /** Sunucuya giden biçim: "+90 532 111 22 33". Geçersizse null. */
    fun international(country: Country, input: String): String? =
        if (!isValid(country, input)) null else "+${country.dial} ${format(country, nationalDigits(country, input))}"

    /**
     * Kayıtlı numarayı ("+905321112233") ülke ve ulusal kısma ayırır; ülke kodu tanınmazsa [fallback] ve numaranın
     * tamamı. Aynı ülke kodunu paylaşanlarda (+1, +7) [fallback] o kodluysa o seçilir.
     */
    fun parse(phone: String?, fallback: Country = default): Pair<Country, String> {
        val raw = phone?.trim().orEmpty()
        if (!raw.startsWith("+") && !raw.startsWith("00")) return fallback to nationalDigits(fallback, raw)
        val digits = raw.filter(Char::isDigit).let { if (raw.startsWith("00")) it.drop(2) else it }
        val match = countries.filter { digits.startsWith(it.dial) }.maxByOrNull { it.dial.length }
            ?: return fallback to digits
        val country = if (fallback.dial == match.dial) fallback else match
        return country to digits.drop(country.dial.length)
    }
}

/**
 * Dil kodundan bayrak: bölge yazılıysa ("en-US") o, değilse dilin en bilinen ülkesi. Bilinmeyen dil için boş.
 */
fun languageFlag(code: String): String {
    val parts = code.replace('_', '-').split('-')
    val region = parts.getOrNull(1)?.takeIf { it.length == 2 }
    val iso = region ?: when (parts.first().lowercase()) {
        "tr" -> "TR"; "en" -> "GB"; "de" -> "DE"; "fr" -> "FR"; "nl" -> "NL"; "ar" -> "SA"; "ru" -> "RU"
        "az" -> "AZ"; "es" -> "ES"; "it" -> "IT"; "uk" -> "UA"; "kk" -> "KZ"; "fa" -> "IR"; "el" -> "GR"
        "bg" -> "BG"; "ka" -> "GE"; "uz" -> "UZ"; "ky" -> "KG"; "tk" -> "TM"; "pl" -> "PL"; "ro" -> "RO"
        "sv" -> "SE"; "da" -> "DK"; "nb", "no", "nn" -> "NO"; "pt" -> "PT"; "ja" -> "JP"; "zh" -> "CN"
        "ko" -> "KR"; "sq" -> "AL"; "bs" -> "BA"; "mk" -> "MK"; "ku" -> "IQ"; "hi" -> "IN"; "ur" -> "PK"
        else -> null
    }
    return iso?.let(PhoneNumbers::flagOf).orEmpty()
}
