package app.kres.app.data

import app.kres.app.data.repository.BrandingCache
import app.kres.app.data.storage.InMemoryCacheStore
import app.kres.shared.model.BrandingDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BrandingCacheTest {
    @Test
    fun keepsLastBrandingAndIgnoresCorruptData() {
        val store = InMemoryCacheStore()
        val cache = BrandingCache(store)
        assertNull(cache.read())

        val branding = BrandingDto(displayName = "Gök Kreşi", logoUrl = "https://cdn/gok.png", version = 3, slug = "gok")
        cache.write(branding)
        assertEquals(branding, BrandingCache(store).read())

        // Eski biçimdeki (renkli) kayıt okunur, renkler atılır; eksik ya da bozuk kayıt yok sayılır.
        store.write("branding", """{"displayName":"Eski","primaryColor":"#C2185B","palette":{"primary":"#C2185B"},"paletteId":"gul","version":2}""")
        assertEquals(BrandingDto(displayName = "Eski", version = 2), cache.read())
        store.write("branding", """{"displayName":"Eksik"}""")
        assertNull(cache.read())
        store.write("branding", "{bozuk")
        assertNull(cache.read())
    }
}
