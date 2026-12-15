package app.kres.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Şeker Bulut tasarımının sabit tonları (onaylı artifact'teki `T.a.L` ve `T.a.D`). Ana renk sabit yeşildir
 * ([SekerBulut.brand]); bunlar onun çevresindeki pastel zemin, yazı ve vurgu renkleridir. Hiçbiri kuruma göre değişmez. [c1]–[c5] tasarımın vurgu renkleridir
 * (nane, güneş, lavanta, gök, mercan); modüllerin kendi renkleri [app.kres.app.ui.design.ModuleColors] içindedir.
 */
@Immutable
data class SekerBulutTokens(
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val ink: Color,
    val muted: Color,
    val line: Color,
    val c1: Color,
    val c2: Color,
    val c3: Color,
    val c4: Color,
    val c5: Color,
    val danger: Color,
    val ok: Color,
    val dark: Boolean,
    /** Zemin, çizgi ve gölgelerin boyandığı renk: sabit ana renk (bkz. [SekerBulut.tokens]). */
    val tint: Color = Color(0xFF963C6E),
) {
    /** Kart, kutucuk ve modül gölgesi: markanın koyu tonunda, hafif ve yumuşak (koyu temada siyah). */
    val shadow: Color get() = if (dark) Color(0x99000000) else mix(tint, 0.45f, Color(0xFF2A2440)).copy(alpha = 0.26f)

    /** Alt menü, başlık çubuğu ve pencere gölgelerinin tonu (koyu temada siyah). */
    val deepShadow: Color get() = if (dark) Color(0xFF000000) else mix(tint, 0.55f, Color(0xFF2A2440))

    /** Eski ad; zemin. */
    val paper: Color get() = bg
}

object SekerBulut {
    val light = SekerBulutTokens(
        bg = Color(0xFFFFF4F8),
        surface = Color(0xFFFFFFFF),
        surface2 = Color(0xFFFFE9F1),
        ink = Color(0xFF3B2D52),
        muted = Color(0xFF76688C),
        line = Color(0xFFF2D9E4),
        c1 = Color(0xFF4FCFAE),
        c2 = Color(0xFFFFC54D),
        c3 = Color(0xFFA68BFF),
        c4 = Color(0xFF5DBBFF),
        c5 = Color(0xFFFF8A65),
        danger = Color(0xFFE0434D),
        ok = Color(0xFF1FA67A),
        dark = false,
    )

    val dark = light.copy(
        bg = Color(0xFF1B1527),
        surface = Color(0xFF271F37),
        surface2 = Color(0xFF33294A),
        ink = Color(0xFFF7F0FF),
        muted = Color(0xFFB8AACE),
        line = Color(0xFF3D3254),
        dark = true,
    )

    /** Uygulamanın tek ana rengi: Şeker Bulut yeşili. Her kurumda aynıdır. */
    val brand = Color(0xFF2F7D6D)

    /** [brand] üzerindeki yazı ve simge rengi. */
    val onBrand = Color.White

    private val lightTokens = forBrand(brand, dark = false)
    private val darkTokens = forBrand(brand, dark = true)
    private val lightColors = BrandColors(brand, onBrand, lightTokens)
    private val darkColors = BrandColors(brand, onBrand, darkTokens)

    /** Sabit palet: açık ya da koyu tema. Kurumdan bağımsızdır. */
    fun tokens(dark: Boolean): SekerBulutTokens = if (dark) darkTokens else lightTokens

    /** Sabit ana renk ve ondan türetilen tonlar. Kurumdan bağımsızdır. */
    fun colors(dark: Boolean): BrandColors = if (dark) darkColors else lightColors

    /**
     * Tek renk sistemi: zemin, ikincil yüzey, çizgi ve gölge ana renkten açılır; her ekran tek bir aileden renk alır.
     */
    private fun forBrand(brand: Color, dark: Boolean): SekerBulutTokens = if (dark) {
        val base = Color(0xFF17151F)
        val card = Color(0xFF23202C)
        this.dark.copy(
            bg = mix(brand, 0.06f, base),
            surface = mix(brand, 0.05f, card),
            surface2 = mix(brand, 0.12f, card),
            line = mix(brand, 0.20f, card),
            muted = mix(brand, 0.20f, Color(0xFFB4B0C2)),
            tint = brand,
        )
    } else {
        light.copy(
            bg = mix(brand, 0.05f, Color.White),
            surface = Color.White,
            surface2 = mix(brand, 0.09f, Color.White),
            line = mix(brand, 0.18f, Color.White),
            ink = Color(0xFF2E2A3A),
            muted = mix(brand, 0.18f, Color(0xFF6E6A7C)),
            tint = brand,
        )
    }
}

val LocalSekerBulut = staticCompositionLocalOf { SekerBulut.tokens(dark = false) }

/** CSS `color-mix(in srgb, a p%, b)`: [a] rengin [fraction] kadarı, [b] rengin kalanı. */
fun mix(a: Color, fraction: Float, b: Color): Color {
    val f = fraction.coerceIn(0f, 1f)
    val alpha = a.alpha * f + b.alpha * (1 - f)
    if (alpha == 0f) return Color.Transparent
    // color-mix saydamlıkla önceden çarpılmış renkleri karıştırır.
    fun ch(x: Float, xa: Float, y: Float, ya: Float) = (((x * xa) * f + (y * ya) * (1 - f)) / alpha).coerceIn(0f, 1f)
    return Color(
        red = ch(a.red, a.alpha, b.red, b.alpha),
        green = ch(a.green, a.alpha, b.green, b.alpha),
        blue = ch(a.blue, a.alpha, b.blue, b.alpha),
        alpha = alpha.coerceIn(0f, 1f),
    )
}

/** Marka rengiyle türetilen renkler (`--brand-soft`, `--brand-ink`, `--cloud`, `--cloud-line`, `--hdbg`). */
@Immutable
data class BrandColors(val brand: Color, val onBrand: Color, val tokens: SekerBulutTokens) {
    /** `color-mix(brand 15%, surface)`: ikincil düğme, bilgi etiketi, vurgu kartı. */
    val soft: Color = mix(brand, 0.15f, tokens.surface)

    /** Açık temada markanın koyusu (%72 + siyah), koyu temada açığı (%55 + beyaz): bağlantı ve etiket yazısı. */
    val ink: Color = if (tokens.dark) mix(brand, 0.55f, Color.White) else mix(brand, 0.72f, Color.Black)

    /** Bulut yolunun kalın şeridi: `color-mix(brand 14%, surface2)` (koyu %22). */
    val cloudLine: Color = mix(brand, if (tokens.dark) 0.22f else 0.14f, tokens.surface2)

    /** Başlıktaki bulutların rengi; koyu temada marka rengine hafifçe boyanır. */
    @Suppress("UNUSED_PARAMETER")
    fun cloud(headerColor: Color = brand): Color = if (tokens.dark) mix(tokens.surface, 0.82f, brand) else tokens.surface

    /**
     * Büyük başlık zemini: `color-mix(brand 16%, bg)`. Tek renk sistemi gereği her ekranın başlığı marka renginden
     * açılır; modül rengi ([headerColor]) yalnızca ikonlarda kalır (önceden her modülün başlığı farklı renkteydi).
     */
    @Suppress("UNUSED_PARAMETER")
    fun header(headerColor: Color = brand): Color = mix(brand, 0.16f, tokens.bg)
}

val LocalBrand = staticCompositionLocalOf { SekerBulut.colors(dark = false) }
