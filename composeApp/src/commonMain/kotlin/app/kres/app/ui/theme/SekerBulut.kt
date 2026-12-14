package app.kres.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Şeker Bulut tasarımının sabit tonları (onaylı artifact'teki `T.a.L` ve `T.a.D`). Marka rengi kurumdan gelir;
 * bunlar onun çevresindeki pastel zemin, yazı ve vurgu renkleridir. [c1]–[c5] tasarımın vurgu renkleridir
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
) {
    /** Kart, kutucuk ve modül gölgesi: `0 12px 26px -16px rgba(150,60,110,.45)` (koyu temada siyah .7). */
    val shadow: Color get() = if (dark) Color(0xB3000000) else Color(0x73963C6E)

    /** Alt menü, başlık çubuğu ve düğme gölgelerinin tonu: `rgb(120,40,90)` (koyu temada siyah). */
    val deepShadow: Color get() = if (dark) Color(0xFF000000) else Color(0xFF78285A)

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

    /** Kurum rengi gelmeden (ortak giriş ekranı) kullanılan renk: Şeker Bulut'un kendi pembesi (`T.a.k[0]`). */
    val defaultBrand = Color(0xFFF2557F)
}

val LocalSekerBulut = staticCompositionLocalOf { SekerBulut.light }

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

    /** Başlıktaki bulutların rengi; koyu temada başlığın rengine hafifçe boyanır. */
    fun cloud(headerColor: Color = brand): Color = if (tokens.dark) mix(tokens.surface, 0.82f, headerColor) else tokens.surface

    /** Büyük başlık zemini: `color-mix(hc 16%, bg)`; [headerColor] ekranın modül rengi, yoksa marka. */
    fun header(headerColor: Color = brand): Color = mix(headerColor, 0.16f, tokens.bg)
}

val LocalBrand = staticCompositionLocalOf { BrandColors(SekerBulut.defaultBrand, Color.White, SekerBulut.light) }
