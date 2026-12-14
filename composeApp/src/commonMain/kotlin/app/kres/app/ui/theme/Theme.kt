package app.kres.app.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import app.kres.shared.model.BrandPalette
import app.kres.shared.model.BrandPalettes

/**
 * Uygulamanın teması kurumun paletinden kurulur ([BrandPalette]; Platform Yönetimi'nden yönetilir).
 * Palet gelmeden (ilk açılış, ortak uygulamanın giriş ekranı) varsayılan şablon kullanılır.
 * Kap (container) renkleri ana renkten türetilir; paletteki rol adları Material rolleriyle eşleşir.
 */
@Composable
fun KresTheme(palette: BrandPalette?, content: @Composable () -> Unit) {
    val p = palette ?: BrandPalettes.default.palette
    // Başka kurumdaki çocuğa geçince tema kısa bir geçişle o kurumun renklerine döner (açılış ekranına dönmeden).
    @Composable fun animated(color: Color) = animateColorAsState(color, tween(ThemeTransitionMillis)).value
    val primary = animated(parseHexColor(p.primary) ?: DefaultBrand)
    val surface = animated(parseHexColor(p.surface) ?: Color.White)
    val onSurface = animated(parseHexColor(p.onSurface) ?: Color(0xFF1C1B1F))
    val secondary = animated(parseHexColor(p.secondary) ?: primary)
    val colors = lightColorScheme(
        primary = primary,
        onPrimary = animated(parseHexColor(p.onPrimary) ?: Color.White),
        primaryContainer = primary.copy(alpha = 0.14f).compositeOver(surface),
        onPrimaryContainer = primary.darken(0.45f),
        secondary = secondary,
        onSecondary = animated(parseHexColor(p.onSecondary) ?: Color.White),
        secondaryContainer = secondary.copy(alpha = 0.10f).compositeOver(surface),
        onSecondaryContainer = secondary.darken(0.5f),
        background = animated(parseHexColor(p.background) ?: Color(0xFFF7F7F5)),
        onBackground = onSurface,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = onSurface.copy(alpha = 0.05f).compositeOver(surface),
        onSurfaceVariant = onSurface.copy(alpha = 0.72f).compositeOver(surface),
        error = Color(0xFFB3261E),
    )
    MaterialTheme(
        colorScheme = colors,
        typography = kresTypography(),
        shapes = Shapes(
            small = RoundedCornerShape(8.dp),
            medium = RoundedCornerShape(14.dp),
            large = RoundedCornerShape(20.dp),
        ),
        content = content,
    )
}

/** Kurumlar arası geçişte renklerin değişme süresi. */
const val ThemeTransitionMillis = 450

/** Marka rengi gelmeden (ortak uygulamanın giriş ekranı) kullanılan renk. */
val DefaultBrand = Color(0xFF2F7D6D)

/** Durum renkleri: yoklama, aidat, onay. */
object StatusColors {
    val positive = Color(0xFF2E7D32)
    val warning = Color(0xFFB26A00)
    val negative = Color(0xFFC62828)
    val neutral = Color(0xFF6B6B6B)
}

/** "#2F7D6D" → Color. Geçersiz değerde null. */
fun parseHexColor(hex: String): Color? {
    val clean = hex.removePrefix("#")
    if (clean.length != 6) return null
    val rgb = clean.toLongOrNull(16) ?: return null
    return Color(0xFF000000 or rgb)
}

private fun Color.darken(fraction: Float) = Color(
    red = red * (1 - fraction),
    green = green * (1 - fraction),
    blue = blue * (1 - fraction),
    alpha = alpha,
)

private fun Color.compositeOver(background: Color): Color {
    val a = alpha
    return Color(
        red = red * a + background.red * (1 - a),
        green = green * a + background.green * (1 - a),
        blue = blue * a + background.blue * (1 - a),
        alpha = 1f,
    )
}
