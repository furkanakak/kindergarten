package app.kres.app.data.storage

/**
 * Gizli olmayan küçük önbellek verisi (kurum markası, dil paketleri) için anahtar-değer deposu.
 * Oturum anahtarı burada tutulmaz; o [TokenStore]'dadır.
 *
 * - Android: SharedPreferences
 * - iOS: NSUserDefaults
 * - Masaüstü: java.util.prefs
 */
interface CacheStore {
    fun read(key: String): String?

    /** null vermek kaydı siler. */
    fun write(key: String, value: String?)
}

class InMemoryCacheStore : CacheStore {
    private val values = mutableMapOf<String, String>()
    override fun read(key: String): String? = values[key]
    override fun write(key: String, value: String?) {
        if (value == null) values.remove(key) else values[key] = value
    }
}
