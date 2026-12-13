package app.kres.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

/**
 * Uygulamanın teması kurumun markasından türetilir (`BrandingDto.primaryColor`).
 * Ortak uygulamada renk girişten sonra kullanıcının kurumundan gelir; kuruma özel derlemede
 * giriş ekranında da aynı renk kullanılır. Böylece white label'a geçişte tema kodu değişmez.
 */
@Composable
fun KresTheme(brandColorHex: String?, content: @Composable () -> Unit) {
    val primary = brandColorHex?.let(::parseHexColor) ?: DefaultBrand
    val colors = lightColorScheme(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = primary.copy(alpha = 0.14f).compositeOver(Color.White),
        onPrimaryContainer = primary.darken(0.45f),
        secondary = primary.darken(0.2f),
        secondaryContainer = primary.copy(alpha = 0.08f).compositeOver(Color.White),
        onSecondaryContainer = primary.darken(0.5f),
        background = Color(0xFFF7F7F5),
        surface = Color.White,
        surfaceVariant = Color(0xFFF0F0EC),
        error = Color(0xFFB3261E),
    )
    MaterialTheme(
        colorScheme = colors,
        shapes = Shapes(
            small = RoundedCornerShape(8.dp),
            medium = RoundedCornerShape(14.dp),
            large = RoundedCornerShape(20.dp),
        ),
        content = content,
    )
}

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
