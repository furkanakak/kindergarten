package app.kres.shared.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Marka kuralları: kısa ad ve logo. Renk kuralı yoktur; renk her kurumda aynı sabit Şeker Bulut paletidir. */
class BrandingRulesTest {

    @Test
    fun brand_slug_rules() {
        assertTrue(BrandSlug.isValid("papatya-cocuk-evi"))
        assertTrue(BrandSlug.isValid("abc"))
        assertFalse(BrandSlug.isValid("ab"))
        assertFalse(BrandSlug.isValid("-papatya"))
        assertFalse(BrandSlug.isValid("papatya-"))
        assertFalse(BrandSlug.isValid("Papatya"))
        assertFalse(BrandSlug.isValid("papatya_evi"))
        assertFalse(BrandSlug.isValid("a".repeat(41)))
    }

    @Test
    fun logo_rules_exclude_svg() {
        assertFalse("image/svg+xml" in BrandLogo.CONTENT_TYPES)
        assertEquals(512 * 1024, BrandLogo.MAX_BYTES)
    }
}
