package app.kres.app.ui.theme

import app.kres.app.ui.design.BackdropHost
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/*
 * Şeker Bulut teması. Renkler sabittir ve her kurumda aynıdır: yeşil ana renk ([SekerBulut.brand]) ve onun çevresindeki
 * pastel zemin, yazı ve vurgu tonları ([SekerBulut.tokens]). Kurumdan yalnızca ad ve logo gelir; renk gelmez
 * (kurum başına palet ve logodan renk çıkarma kaldırıldı). Telefon koyu temadaysa uygulama da koyu açılır.
 */
/** Testler ve ekran görüntüleri için: null değilse sistem temasının yerine geçer. */
var ForcedDarkTheme: Boolean? = null

@Composable
fun KresTheme(dark: Boolean = ForcedDarkTheme ?: isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val tokens = SekerBulut.tokens(dark)
    val colors = SekerBulut.colors(dark)
    val brand = colors.brand
    val onBrand = colors.onBrand
    val scheme = if (dark) {
        darkColorScheme(
            primary = brand, onPrimary = onBrand, primaryContainer = colors.soft, onPrimaryContainer = colors.ink,
            secondary = brand, onSecondary = onBrand, secondaryContainer = colors.soft, onSecondaryContainer = colors.ink,
            tertiary = tokens.c3, background = tokens.bg, onBackground = tokens.ink, surface = tokens.surface,
            onSurface = tokens.ink, surfaceVariant = tokens.surface2, onSurfaceVariant = tokens.muted,
            surfaceContainerLowest = tokens.surface, surfaceContainerLow = tokens.surface, surfaceContainer = tokens.surface,
            surfaceContainerHigh = tokens.surface2, surfaceContainerHighest = tokens.surface2,
            outline = tokens.muted, outlineVariant = tokens.line, error = tokens.danger, onError = Color.White,
        )
    } else {
        lightColorScheme(
            primary = brand, onPrimary = onBrand, primaryContainer = colors.soft, onPrimaryContainer = colors.ink,
            secondary = brand, onSecondary = onBrand, secondaryContainer = colors.soft, onSecondaryContainer = colors.ink,
            tertiary = tokens.c3, background = tokens.bg, onBackground = tokens.ink, surface = tokens.surface,
            onSurface = tokens.ink, surfaceVariant = tokens.surface2, onSurfaceVariant = tokens.muted,
            surfaceContainerLowest = tokens.surface, surfaceContainerLow = tokens.surface, surfaceContainer = tokens.surface,
            surfaceContainerHigh = tokens.surface2, surfaceContainerHighest = tokens.surface2,
            outline = tokens.muted, outlineVariant = tokens.line, error = tokens.danger, onError = Color.White,
        )
    }
    CompositionLocalProvider(LocalSekerBulut provides tokens, LocalBrand provides colors) {
        MaterialTheme(
            colorScheme = scheme,
            typography = kresTypography(),
            // --rs 20 (kutucuk), --r 26 (kart), alt sayfa 34.
            shapes = Shapes(
                extraSmall = RoundedCornerShape(12.dp),
                small = RoundedCornerShape(16.dp),
                medium = RoundedCornerShape(20.dp),
                large = RoundedCornerShape(26.dp),
                extraLarge = RoundedCornerShape(34.dp),
            ),
            content = { BackdropHost(content) },
        )
    }
}

/** Durum renkleri: yoklama, aidat, onay (rozetlerin yazı tonları; bkz. [app.kres.app.ui.design.Badge]). */
object StatusColors {
    val positive = SekerBulut.light.ok
    val warning = mix(SekerBulut.light.c2, 0.35f, SekerBulut.light.ink)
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

internal fun Color.darken(fraction: Float) = mix(this, 1 - fraction, Color.Black)

internal fun Color.compositeOver(background: Color): Color = mix(copy(alpha = 1f), alpha, background)
