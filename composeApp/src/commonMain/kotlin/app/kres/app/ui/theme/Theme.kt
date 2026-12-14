package app.kres.app.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import app.kres.shared.model.BrandPalette
import app.kres.shared.model.BrandPalettes

/**
 * Şeker Bulut teması. Kurumun paletinden yalnızca marka rengi ([BrandPalette.primary] ve üzerindeki yazı rengi) alınır;
 * zemin, yazı ve vurgu renkleri tasarımın kendi pastel tonlarıdır. Zemin ve kaplar marka renginden hafifçe boyanır,
 * böylece her kurum kendi renginde ama aynı sıcak görünümde açılır. Palet gelmeden varsayılan şablon kullanılır.
 * Başka kurumdaki çocuğa geçince renkler [ThemeTransitionMillis] içinde yeni kuruma döner (açılış ekranına dönmeden).
 */
@Composable
fun KresTheme(palette: BrandPalette?, content: @Composable () -> Unit) {
    val p = palette ?: BrandPalettes.default.palette
    @Composable fun animated(color: Color) = animateColorAsState(color, tween(ThemeTransitionMillis)).value
    val brand = animated(parseHexColor(p.primary) ?: DefaultBrand)
    val onBrand = animated(parseHexColor(p.onPrimary) ?: Color.White)
    val tokens = SekerBulut.light
    val background = brand.copy(alpha = 0.035f).compositeOver(tokens.paper)
    val colors = lightColorScheme(
        primary = brand,
        onPrimary = onBrand,
        primaryContainer = brand.copy(alpha = 0.16f).compositeOver(tokens.surface),
        onPrimaryContainer = brand.darken(0.45f),
        secondary = brand,
        onSecondary = onBrand,
        secondaryContainer = brand.copy(alpha = 0.10f).compositeOver(tokens.surface),
        onSecondaryContainer = brand.darken(0.5f),
        tertiary = tokens.c3,
        background = background,
        onBackground = tokens.ink,
        surface = tokens.surface,
        onSurface = tokens.ink,
        surfaceVariant = brand.copy(alpha = 0.07f).compositeOver(tokens.surface2),
        onSurfaceVariant = tokens.muted,
        surfaceContainerLowest = tokens.surface,
        surfaceContainerLow = tokens.surface,
        surfaceContainer = tokens.surface,
        surfaceContainerHigh = tokens.surface2,
        surfaceContainerHighest = tokens.surface2,
        outline = tokens.line.darken(0.15f),
        outlineVariant = tokens.line,
        error = tokens.danger,
    )
    CompositionLocalProvider(LocalSekerBulut provides tokens) {
        MaterialTheme(
            colorScheme = colors,
            typography = kresTypography(),
            shapes = Shapes(
                extraSmall = RoundedCornerShape(10.dp),
                small = RoundedCornerShape(14.dp),
                medium = RoundedCornerShape(20.dp),
                large = RoundedCornerShape(26.dp),
                extraLarge = RoundedCornerShape(34.dp),
            ),
            content = content,
        )
    }
}

/** Kurumlar arası geçişte renklerin değişme süresi. */
const val ThemeTransitionMillis = 450

/** Marka rengi gelmeden (ortak uygulamanın giriş ekranı) kullanılan renk. */
val DefaultBrand = Color(0xFF2F7D6D)

/** Durum renkleri: yoklama, aidat, onay. */
object StatusColors {
    val positive = SekerBulut.light.ok
    val warning = Color(0xFFB26A00)
    val negative = SekerBulut.light.danger
    val neutral = SekerBulut.light.muted
}

/** "#2F7D6D" → Color. Geçersiz değerde null. */
fun parseHexColor(hex: String): Color? {
    val clean = hex.removePrefix("#")
    if (clean.length != 6) return null
    val rgb = clean.toLongOrNull(16) ?: return null
    return Color(0xFF000000 or rgb)
}

internal fun Color.darken(fraction: Float) = Color(
    red = red * (1 - fraction),
    green = green * (1 - fraction),
    blue = blue * (1 - fraction),
    alpha = alpha,
)

internal fun Color.compositeOver(background: Color): Color {
    val a = alpha
    return Color(
        red = red * a + background.red * (1 - a),
        green = green * a + background.green * (1 - a),
        blue = blue * a + background.blue * (1 - a),
        alpha = 1f,
    )
}
