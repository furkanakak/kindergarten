package app.kres.app.data

import app.kres.app.data.repository.BrandingCache
import app.kres.app.data.storage.InMemoryCacheStore
import app.kres.shared.model.BrandPalettes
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

        val gok = BrandPalettes.byId("gok")!!.palette
        val branding = BrandingDto(displayName = "Gök Kreşi", primaryColor = gok.primary, palette = gok, paletteId = "gok", version = 3, slug = "gok")
        cache.write(branding)
        assertEquals(branding, BrandingCache(store).read())

        // Eski biçimde (paletsiz) ya da bozuk kayıt yok sayılır; tema varsayılan paletle açılır.
        store.write("branding", """{"displayName":"Eski","primaryColor":"#2F7D6D"}""")
        assertNull(cache.read())
        store.write("branding", "{bozuk")
        assertNull(cache.read())
    }
}
