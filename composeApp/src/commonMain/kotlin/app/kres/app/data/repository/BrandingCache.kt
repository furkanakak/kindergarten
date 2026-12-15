package app.kres.app.data.repository

import app.kres.app.data.storage.CacheStore
import app.kres.shared.model.BrandingDto
import kotlinx.serialization.json.Json

/**
 * Son görülen kurum markası. Uygulama açılırken, sunucudan yanıt gelmeden ya da sunucuya ulaşılamadığında
 * giriş ekranı kurum adı ve logosuyla bununla açılır; her başarılı /me yanıtı önbelleği tazeler.
 */
class BrandingCache(private val store: CacheStore, private val json: Json = Json { ignoreUnknownKeys = true }) {
    fun read(): BrandingDto? = store.read(KEY)?.let { runCatching { json.decodeFromString(BrandingDto.serializer(), it) }.getOrNull() }

    fun write(branding: BrandingDto) {
        if (read()?.let { it == branding } == true) return
        store.write(KEY, json.encodeToString(BrandingDto.serializer(), branding))
    }

    private companion object {
        const val KEY = "branding"
    }
}
