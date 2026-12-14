package app.kres.shared.i18n

import kotlin.concurrent.Volatile

/**
 * Geçerli dil paketi. Uygulama açılışta cihazdaki paketi, sunucudan yenisi gelince onu [use] ile verir;
 * metinler [TextKey] üzerinden buradan okunur. Bir arayüz katmanı (Compose) dil değişince ekranı yeniden
 * çizmekle yükümlüdür; bu nesne yalnızca hangi metnin gösterileceğini bilir.
 */
object Texts {
    const val DEFAULT_LOCALE = "tr"

    @Volatile
    private var current: Map<String, String> = emptyMap()

    @Volatile
    var locale: String = DEFAULT_LOCALE
        private set

    /** [remote]: sunucudan inen geçersiz kılmalar (yalnızca değişen metinler). */
    fun use(locale: String, remote: Map<String, String> = emptyMap()) {
        current = EmbeddedTexts.forLocale(locale) + remote
        this.locale = locale
    }

    fun resolve(key: TextKey): String = current[key.id] ?: key.default

    private val placeholder = Regex("\\{(\\d+)\\}")

    fun format(template: String, args: Array<out Any?>): String =
        if (args.isEmpty()) template
        else placeholder.replace(template) { m -> args.getOrNull(m.groupValues[1].toInt())?.toString() ?: m.value }

    fun placeholders(template: String): Int =
        placeholder.findAll(template).map { it.groupValues[1].toInt() }.distinct().count()
}
