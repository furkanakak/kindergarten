package app.kres.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import app.kres.app.resources.Res
import app.kres.app.resources.baloo2_bold
import app.kres.app.resources.baloo2_extrabold
import app.kres.app.resources.baloo2_medium
import app.kres.app.resources.baloo2_semibold
import app.kres.app.resources.nunito_bold
import app.kres.app.resources.nunito_extrabold
import app.kres.app.resources.nunito_regular
import app.kres.app.resources.nunito_semibold
import org.jetbrains.compose.resources.Font

/**
 * Şeker Bulut yazı tipleri: başlıklar Baloo 2 (yuvarlak, sıcak), metin Nunito (okunaklı).
 * İkisi de SIL Open Font License 1.1 ile ücretsizdir (licenses/fonts). Dosyalar Latin ve Türkçe harflere indirgenmiştir.
 */
@Composable
private fun headingFamily() = FontFamily(
    Font(Res.font.baloo2_medium, FontWeight.Medium),
    Font(Res.font.baloo2_semibold, FontWeight.SemiBold),
    Font(Res.font.baloo2_bold, FontWeight.Bold),
    Font(Res.font.baloo2_extrabold, FontWeight.ExtraBold),
)

@Composable
private fun bodyFamily() = FontFamily(
    Font(Res.font.nunito_regular, FontWeight.Normal),
    Font(Res.font.nunito_semibold, FontWeight.SemiBold),
    Font(Res.font.nunito_bold, FontWeight.Bold),
    Font(Res.font.nunito_extrabold, FontWeight.ExtraBold),
)

/** Material ölçekleri korunur; yalnızca aile ve ağırlık değişir. */
@Composable
fun kresTypography(): Typography {
    val heading = headingFamily()
    val body = bodyFamily()
    val base = Typography()
    fun TextStyle.heading(weight: FontWeight) = copy(fontFamily = heading, fontWeight = weight)
    fun TextStyle.body(weight: FontWeight = FontWeight.Normal) = copy(fontFamily = body, fontWeight = weight)
    return Typography(
        displayLarge = base.displayLarge.heading(FontWeight.ExtraBold),
        displayMedium = base.displayMedium.heading(FontWeight.ExtraBold),
        displaySmall = base.displaySmall.heading(FontWeight.Bold),
        headlineLarge = base.headlineLarge.heading(FontWeight.ExtraBold),
        headlineMedium = base.headlineMedium.heading(FontWeight.Bold),
        headlineSmall = base.headlineSmall.heading(FontWeight.Bold),
        titleLarge = base.titleLarge.heading(FontWeight.Bold),
        titleMedium = base.titleMedium.heading(FontWeight.SemiBold),
        titleSmall = base.titleSmall.heading(FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.body(),
        bodyMedium = base.bodyMedium.body(),
        bodySmall = base.bodySmall.body(),
        labelLarge = base.labelLarge.body(FontWeight.Bold),
        labelMedium = base.labelMedium.body(FontWeight.SemiBold),
        labelSmall = base.labelSmall.body(FontWeight.SemiBold),
    )
}
