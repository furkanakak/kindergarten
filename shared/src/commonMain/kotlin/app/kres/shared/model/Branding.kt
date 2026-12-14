package app.kres.shared.model

import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Kurumun renk paleti. Uygulama ve web temayı yalnızca bundan kurar; rollere göre adlandırılmıştır
 * (ana renk, üzerindeki yazı, zemin…), böylece yeni bir ekran rengi "hangi rol" diye seçer, kodla değil.
 * Değerler #RRGGBB biçimindedir.
 */
@Serializable
data class BrandPalette(
    /** Düğmeler, seçili sekme, bağlantılar. */
    val primary: String,
    /** [primary] üzerindeki yazı ve simgeler. */
    val onPrimary: String,
    /** İkincil vurgu: etiketler, rozetler. */
    val secondary: String,
    val onSecondary: String,
    /** Sayfa zemini. */
    val background: String,
    /** Kartlar ve paneller. */
    val surface: String,
    /** [surface] ve [background] üzerindeki ana yazı. */
    val onSurface: String,
) {
    fun colors(): Map<String, String> = linkedMapOf(
        "primary" to primary, "onPrimary" to onPrimary, "secondary" to secondary, "onSecondary" to onSecondary,
        "background" to background, "surface" to surface, "onSurface" to onSurface,
    )

    companion object {
        /** Tek ana renkten okunur bir palet türetir (eski kayıtlar ve hızlı kurulum için). */
        fun fromPrimary(primary: String): BrandPalette {
            val p = Contrast.normalize(primary) ?: BrandPalettes.default.palette.primary
            val on = Contrast.readableOn(p)
            return BrandPalette(
                primary = p, onPrimary = on, secondary = p, onSecondary = on,
                background = "#F7F7F5", surface = "#FFFFFF", onSurface = "#1C1B1F",
            )
        }
    }
}

/** Hazır palet: Platform Yönetimi'nde tek tıkla seçilir. */
@Serializable
data class PaletteTemplate(val id: String, val name: String, val palette: BrandPalette)

/**
 * Hazır paletler. Hepsi [BrandPalette.contrastProblems] denetiminden geçer (testli). Yeni şablon eklemek için
 * listeye bir satır eklemek yeter; kurumlarda şablonun kimliği saklanır, şablon güncellenirse kurumlar da güncellenir.
 */
object BrandPalettes {
    val templates: List<PaletteTemplate> = listOf(
        PaletteTemplate("orman", "Orman yeşili", BrandPalette("#2F7D6D", "#FFFFFF", "#7A5C1E", "#FFFFFF", "#F7F7F5", "#FFFFFF", "#1C1B1F")),
        PaletteTemplate("gok", "Gök mavisi", BrandPalette("#1F5FAD", "#FFFFFF", "#0F766E", "#FFFFFF", "#F5F8FC", "#FFFFFF", "#172033")),
        PaletteTemplate("gul", "Gül", BrandPalette("#C2185B", "#FFFFFF", "#6A3D9A", "#FFFFFF", "#FCF6F8", "#FFFFFF", "#2A1720")),
        PaletteTemplate("kehribar", "Kehribar", BrandPalette("#B45309", "#FFFFFF", "#365314", "#FFFFFF", "#FFFBEF", "#FFFFFF", "#1F1A10")),
        PaletteTemplate("lavanta", "Lavanta", BrandPalette("#6D4BB5", "#FFFFFF", "#B4235A", "#FFFFFF", "#F8F6FC", "#FFFFFF", "#1E1A2B")),
        PaletteTemplate("mercan", "Mercan", BrandPalette("#C2410C", "#FFFFFF", "#155E75", "#FFFFFF", "#FDF7F4", "#FFFFFF", "#231812")),
        PaletteTemplate("gece", "Gece", BrandPalette("#334155", "#FFFFFF", "#0E7490", "#FFFFFF", "#F4F5F7", "#FFFFFF", "#0F172A")),
        PaletteTemplate("kiraz", "Kiraz", BrandPalette("#B91C1C", "#FFFFFF", "#1D4ED8", "#FFFFFF", "#FEF7F7", "#FFFFFF", "#241414")),
        PaletteTemplate("deniz", "Deniz", BrandPalette("#0E7490", "#FFFFFF", "#B45309", "#FFFFFF", "#F3FAFC", "#FFFFFF", "#0F1E24")),
        PaletteTemplate("zeytin", "Zeytin", BrandPalette("#4D7C0F", "#FFFFFF", "#7C3AED", "#FFFFFF", "#F8FBF3", "#FFFFFF", "#18200F")),
        PaletteTemplate("seker", "Şeker pembesi", BrandPalette("#C2255C", "#FFFFFF", "#0E7490", "#FFFFFF", "#FFF5F8", "#FFFFFF", "#2A1620")),
    )

    val default: PaletteTemplate get() = templates.first()

    fun byId(id: String?): PaletteTemplate? = templates.firstOrNull { it.id == id }

    /**
     * Logodan çıkarılan rengin en yakın hazır paleti. Logonun kendi rengi doğrudan kullanılmaz: açık ya da soluk bir
     * renk düğme ve yazıda okunmaz; hazır paletler okunurluk denetiminden geçmiştir. Uzaklık renk tonu ağırlıklı
     * ölçülür (mavi logo gece grisine değil gök mavisine düşer).
     */
    fun nearest(hex: String): PaletteTemplate {
        val target = Hsl.of(Contrast.normalize(hex) ?: return default)
        return templates.minBy { t ->
            val c = Hsl.of(t.palette.primary)
            val dh = kotlin.math.abs(target.h - c.h).let { if (it > 180) 360 - it else it } / 180.0
            2.0 * dh * kotlin.math.min(target.s, c.s).coerceAtLeast(0.2) / 0.2 * 0.2 + kotlin.math.abs(target.s - c.s) + 0.5 * kotlin.math.abs(target.l - c.l)
        }
    }
}

/** HSL: ton (0-360), doygunluk ve açıklık (0-1). */
data class Hsl(val h: Double, val s: Double, val l: Double) {
    companion object {
        fun of(hex: String): Hsl {
            val n = Contrast.normalize(hex) ?: error("Geçersiz renk: $hex")
            val r = n.substring(1, 3).toInt(16) / 255.0
            val g = n.substring(3, 5).toInt(16) / 255.0
            val b = n.substring(5, 7).toInt(16) / 255.0
            val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
            val l = (mx + mn) / 2
            if (mx == mn) return Hsl(0.0, 0.0, l)
            val d = mx - mn
            val s = if (l > 0.5) d / (2 - mx - mn) else d / (mx + mn)
            val h = when (mx) {
                r -> (g - b) / d + (if (g < b) 6 else 0)
                g -> (b - r) / d + 2
                else -> (r - g) / d + 4
            } * 60
            return Hsl(h, s, l)
        }
    }
}

/** Okunurluk sorunu: hangi iki renk, oranı ve gereken en az oran. */
@Serializable
data class ContrastProblem(val foreground: String, val background: String, val ratio: Double, val required: Double, val message: String)

/**
 * WCAG 2.1 kontrast hesabı. Yazı için en az 4.5:1 (AA), ana rengin zemin üzerinde bir düğme olarak
 * seçilebilmesi için en az 3:1 istenir. Sunucu kaydederken, Platform Yönetimi düzenlerken aynı kodu kullanır.
 */
object Contrast {
    const val TEXT = 4.5
    const val UI = 3.0
    private val HEX = Regex("^#[0-9A-Fa-f]{6}$")

    /** "#abcdef" → "#ABCDEF"; geçersizse null. */
    fun normalize(hex: String): String? = hex.trim().takeIf { HEX.matches(it) }?.uppercase()

    fun luminance(hex: String): Double {
        val n = normalize(hex) ?: error("Geçersiz renk: $hex")
        fun channel(i: Int): Double {
            val c = n.substring(i, i + 2).toInt(16) / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(1) + 0.7152 * channel(3) + 0.0722 * channel(5)
    }

    fun ratio(a: String, b: String): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /** Verilen zeminde daha okunur olan yazı rengi: beyaz ya da koyu. */
    fun readableOn(background: String): String =
        if (ratio("#FFFFFF", background) >= ratio("#1C1B1F", background)) "#FFFFFF" else "#1C1B1F"
}

private val PALETTE_LABELS = mapOf(
    "primary" to "Ana renk", "onPrimary" to "Ana renk üstü yazı", "secondary" to "İkincil renk",
    "onSecondary" to "İkincil renk üstü yazı", "background" to "Zemin", "surface" to "Kart", "onSurface" to "Yazı",
)

/** Renk alanının Türkçe adı (Platform Yönetimi formu ve hata mesajları). */
fun paletteColorLabel(key: String): String = PALETTE_LABELS[key] ?: key

/** Geçersiz renk alanları; boşsa hepsi #RRGGBB. */
fun BrandPalette.invalidColors(): List<String> = colors().filterValues { Contrast.normalize(it) == null }.keys.toList()

/** Paletteki okunurluk sorunları; boş liste palet kullanılabilir demektir. Önce [invalidColors] boş olmalı. */
fun BrandPalette.contrastProblems(): List<ContrastProblem> {
    val checks = listOf(
        Triple("onPrimary", "primary", Contrast.TEXT),
        Triple("onSecondary", "secondary", Contrast.TEXT),
        Triple("onSurface", "surface", Contrast.TEXT),
        Triple("onSurface", "background", Contrast.TEXT),
        Triple("primary", "surface", Contrast.UI),
    )
    val c = colors()
    return checks.mapNotNull { (fg, bg, required) ->
        val r = Contrast.ratio(c.getValue(fg), c.getValue(bg))
        if (r >= required) null
        else ContrastProblem(
            foreground = fg, background = bg, ratio = (r * 100).toInt() / 100.0, required = required,
            message = "${paletteColorLabel(fg)} ile ${paletteColorLabel(bg)} arasındaki kontrast ${(r * 100).toInt() / 100.0}:1; en az $required:1 olmalı",
        )
    }
}

/** Kuruma özel giriş adresindeki kısa ad: küçük harf, rakam ve tire (ör. "papatya-cocuk-evi"). */
object BrandSlug {
    private val PATTERN = Regex("^[a-z0-9](?:[a-z0-9-]{1,38}[a-z0-9])$")
    fun isValid(slug: String) = PATTERN.matches(slug)
}

/** Logo kuralları: küçük bir raster görsel; SVG kabul edilmez (içinde betik taşıyabilir). */
object BrandLogo {
    const val MAX_BYTES = 512 * 1024
    val CONTENT_TYPES = listOf("image/png", "image/jpeg", "image/webp")
}
