package app.kres.shared.model

/*
 * Kurum markası yalnızca ad ve logodan oluşur. Renk kuruma göre değişmez: uygulama ve web her kurumda aynı sabit
 * Şeker Bulut paletini (yeşil ana renk, açık ve koyu tema) kullanır. Kurum başına palet ve logodan renk çıkarma kaldırıldı.
 */

/** Kuruma özel giriş adresindeki kısa ad: küçük harf, rakam ve tire (ör. "papatya-cocuk-evi"). */
object BrandSlug {
    private val PATTERN = Regex("^[a-z0-9](?:[a-z0-9-]{1,38}[a-z0-9])$")
    fun isValid(slug: String) = PATTERN.matches(slug)
}

/** Logo kuralları: küçük bir raster görsel; SVG kabul edilmez (içinde betik taşıyabilir). */
object BrandLogo {
    const val MAX_BYTES = 512 * 1024
    val CONTENT_TYPES = listOf("image/png", "image/jpeg", "image/webp")
}
