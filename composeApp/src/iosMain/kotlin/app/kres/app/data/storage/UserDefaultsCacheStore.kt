package app.kres.app.data.storage

import platform.Foundation.NSUserDefaults

/** iOS'ta önbellek: NSUserDefaults (şifresiz; gizli veri konmaz). */
class UserDefaultsCacheStore(
    private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
) : CacheStore {
    override fun read(key: String): String? = defaults.stringForKey(PREFIX + key)

    override fun write(key: String, value: String?) {
        if (value == null) defaults.removeObjectForKey(PREFIX + key) else defaults.setObject(value, PREFIX + key)
    }

    private companion object {
        const val PREFIX = "kres.cache."
    }
}
