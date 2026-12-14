package app.kres.shared.model

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BrandingRulesTest {

    @Test
    fun normalize_accepts_only_rrggbb_and_uppercases() {
        assertEquals("#ABCDEF", Contrast.normalize(" #abcdef "))
        assertNull(Contrast.normalize("#abc"))
        assertNull(Contrast.normalize("abcdef"))
        assertNull(Contrast.normalize("#GGGGGG"))
    }

    @Test
    fun contrast_ratio_matches_wcag_extremes() {
        assertTrue(abs(Contrast.ratio("#000000", "#FFFFFF") - 21.0) < 0.01)
        assertTrue(abs(Contrast.ratio("#777777", "#777777") - 1.0) < 0.0001)
        assertEquals(Contrast.ratio("#2F7D6D", "#FFFFFF"), Contrast.ratio("#FFFFFF", "#2F7D6D"))
    }

    @Test
    fun luminance_rejects_invalid_colors() {
        assertFailsWith<IllegalStateException> { Contrast.luminance("red") }
    }

    @Test
    fun readable_on_picks_white_for_dark_and_dark_for_light() {
        assertEquals("#FFFFFF", Contrast.readableOn("#1F5FAD"))
        assertEquals("#1C1B1F", Contrast.readableOn("#FFF59D"))
    }

    @Test
    fun every_template_passes_contrast_checks_and_ids_are_unique() {
        BrandPalettes.templates.forEach {
            assertTrue(it.palette.invalidColors().isEmpty(), it.id)
            assertTrue(it.palette.contrastProblems().isEmpty(), "${it.id}: ${it.palette.contrastProblems()}")
        }
        assertEquals(BrandPalettes.templates.size, BrandPalettes.templates.map { it.id }.toSet().size)
    }

    @Test
    fun default_and_lookup_by_id() {
        assertEquals("orman", BrandPalettes.default.id)
        assertEquals("gok", BrandPalettes.byId("gok")?.id)
        assertNull(BrandPalettes.byId("yok"))
        assertNull(BrandPalettes.byId(null))
    }

    @Test
    fun nearest_template_follows_hue() {
        assertEquals("gok", BrandPalettes.nearest("#2266BB").id)
        assertEquals("orman", BrandPalettes.nearest("invalid").id)
    }

    @Test
    fun palette_from_primary_is_readable_and_falls_back_on_invalid_input() {
        val p = BrandPalette.fromPrimary("#1f5fad")
        assertEquals("#1F5FAD", p.primary)
        assertTrue(p.contrastProblems().none { it.foreground == "onPrimary" })
        assertEquals(BrandPalettes.default.palette.primary, BrandPalette.fromPrimary("nope").primary)
    }

    @Test
    fun contrast_problems_report_unreadable_pairs_with_labels() {
        val bad = BrandPalettes.default.palette.copy(onPrimary = BrandPalettes.default.palette.primary)
        val problems = bad.contrastProblems()
        assertEquals(1, problems.size)
        assertEquals("onPrimary", problems.single().foreground)
        assertEquals(Contrast.TEXT, problems.single().required)
        assertTrue(problems.single().message.startsWith("Ana renk üstü yazı ile Ana renk"))
    }

    @Test
    fun invalid_colors_lists_bad_fields() {
        val p = BrandPalettes.default.palette.copy(surface = "white", onSurface = "#12")
        assertEquals(listOf("surface", "onSurface"), p.invalidColors())
    }

    @Test
    fun palette_color_label_falls_back_to_key() {
        assertEquals("Zemin", paletteColorLabel("background"))
        assertEquals("unknown", paletteColorLabel("unknown"))
    }

    @Test
    fun hsl_of_primary_colors() {
        val red = Hsl.of("#FF0000")
        assertEquals(0.0, red.h)
        assertEquals(1.0, red.s)
        assertEquals(0.5, red.l)
        assertEquals(0.0, Hsl.of("#808080").s)
        assertTrue(abs(Hsl.of("#0000FF").h - 240.0) < 0.001)
    }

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
