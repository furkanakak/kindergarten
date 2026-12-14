package app.kres.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Şeker Bulut tasarımının sabit tonları (onaylanan şablon "a"). Marka rengi kurumdan gelir; bunlar onun çevresindeki
 * pastel zemin, yazı ve vurgu renkleridir. [c1]–[c5] modül renkleridir (yoklama, yemek, uyku, etkinlik, ilaç ...).
 */
@Immutable
data class SekerBulutTokens(
    val paper: Color,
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
    /** Kartların yumuşak, pembe-mor gölgesi. */
    val shadow: Color,
)

object SekerBulut {
    val light = SekerBulutTokens(
        paper = Color(0xFFFFF5F8),
        surface = Color(0xFFFFFFFF),
        surface2 = Color(0xFFFFF0F5),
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
        shadow = Color(0x73963C6E),
    )
}

val LocalSekerBulut = staticCompositionLocalOf { SekerBulut.light }
