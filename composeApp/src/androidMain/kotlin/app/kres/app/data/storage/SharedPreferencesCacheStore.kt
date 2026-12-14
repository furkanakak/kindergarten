package app.kres.app.data.storage

import android.content.Context

/** Android'de önbellek: uygulamaya özel SharedPreferences dosyası (şifresiz; gizli veri konmaz). */
class SharedPreferencesCacheStore(context: Context) : CacheStore {
    private val prefs = context.getSharedPreferences("kres_cache", Context.MODE_PRIVATE)

    override fun read(key: String): String? = prefs.getString(key, null)

    override fun write(key: String, value: String?) {
        prefs.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
    }
}
