package app.kres.app.data.storage

import java.util.prefs.Preferences

/**
 * Masaüstünde önbellek: kullanıcı tercih deposu. Java tercihleri bir değerde en çok 8 KB tutar;
 * daha uzun değerler (dil paketleri) parçalara bölünerek yazılır.
 */
class PreferencesCacheStore(
    private val prefs: Preferences = Preferences.userRoot().node("app/kres/cache"),
) : CacheStore {
    override fun read(key: String): String? {
        val parts = prefs.getInt("$key.parts", -1)
        if (parts < 0) return null
        return buildString { repeat(parts) { append(prefs.get("$key.$it", "")) } }
    }

    override fun write(key: String, value: String?) {
        val old = prefs.getInt("$key.parts", 0)
        repeat(old) { prefs.remove("$key.$it") }
        if (value == null) {
            prefs.remove("$key.parts")
        } else {
            val chunks = value.chunked(CHUNK).ifEmpty { listOf("") }
            chunks.forEachIndexed { i, c -> prefs.put("$key.$i", c) }
            prefs.putInt("$key.parts", chunks.size)
        }
        prefs.flush()
    }

    private companion object {
        // Preferences.MAX_VALUE_LENGTH 8192 karakterdir.
        const val CHUNK = 4000
    }
}
