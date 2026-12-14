package app.kres.shared.i18n

import kotlinx.serialization.Serializable

/** Desteklenen dil. [version] her metin değişikliğinde artar; istemci yalnızca daha yenisini indirir. */
@Serializable
data class LanguageDto(
    /** "tr", "en", "de", "ar"… (ISO 639-1, isteğe bağlı bölge: "pt-BR"). */
    val code: String,
    /** Dilin kendi adıyla: "Türkçe", "English", "Deutsch". */
    val name: String,
    val version: Int,
    /** Sağdan sola yazılan dil (Arapça, Farsça…). */
    val rtl: Boolean = false,
    val enabled: Boolean = true,
)

/**
 * Bir dilin sunucudaki metinleri. `since` verilirse yalnızca o sürümden sonra değişenler gelir ([full] false);
 * [removed] gömülü metne geri dönen anahtarlardır. İstemci bunu cihazdaki paketin üstüne uygular.
 */
@Serializable
data class TextPackDto(
    val locale: String,
    val version: Int,
    val full: Boolean,
    val entries: Map<String, String>,
    val removed: List<String> = emptyList(),
)

/** Platform Yönetimi metin düzenleyicisinin bir satırı. */
@Serializable
data class TextEntryDto(
    val key: String,
    /** Gömülü Türkçe metin (kaynak). */
    val source: String,
    /** Bu dilin uygulamaya gömülü hâli; yoksa null (Türkçeye düşer). */
    val embedded: String? = null,
    /** Sunucudan verilen değer; yoksa gömülü metin kullanılır. */
    val value: String? = null,
)

/** Metin değişiklikleri: anahtar → yeni değer; null değer gömülü metne geri döndürür. */
@Serializable
data class UpdateTextsRequest(val changes: Map<String, String?>)

@Serializable
data class CreateLanguageRequest(val code: String, val name: String, val rtl: Boolean = false)

@Serializable
data class UpdateLanguageRequest(val name: String, val enabled: Boolean, val rtl: Boolean = false)

object LanguageCode {
    private val PATTERN = Regex("^[a-z]{2}(-[A-Z]{2})?$")
    fun isValid(code: String) = PATTERN.matches(code)

    /** "pt-BR" → "pt": bölgeli dil yoksa ana dile düşmek için. */
    fun base(code: String) = code.substringBefore('-')
}
