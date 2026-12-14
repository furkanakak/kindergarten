package app.kres.shared.i18n

/**
 * Uygulamadaki bir metnin anahtarı ve gömülü Türkçe hâli.
 *
 * Metin her zaman bu anahtarla istenir: `AppText.loginTitle()`. Değer sırayla şuradan gelir:
 * 1. sunucudan inen ve cihazda saklanan dil paketi (Platform Yönetimi'nde düzenlenir),
 * 2. uygulamaya gömülü paket ([EmbeddedTexts]),
 * 3. buradaki Türkçe [default].
 * Böylece sunucuya ulaşılamasa da ekran boş kalmaz; metin değiştirmek için yeni sürüm gerekmez.
 *
 * Değişkenli metinlerde yer tutucular `{0}`, `{1}` biçimindedir: `AppText.lastLogin(tarih)`.
 */
class TextKey(val id: String, val default: String) {
    operator fun invoke(vararg args: Any?): String = Texts.format(Texts.resolve(this), args)

    /** Metindeki yer tutucu sayısı; çeviride aynı sayıda olmalı (sunucu denetler). */
    val placeholderCount: Int get() = Texts.placeholders(default)

    override fun toString(): String = id
}
