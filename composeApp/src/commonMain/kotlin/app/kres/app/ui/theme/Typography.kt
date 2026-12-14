package app.kres.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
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

/**
 * Material ölçekleri tasarımın ölçülerine bağlanır (px → sp):
 * - headlineLarge 34/1.04 Baloo 800: büyük başlık (`.hd-t`)
 * - headlineSmall 22 Baloo 800: alt sayfa başlığı (`.sh-c h3`)
 * - titleLarge 20 Baloo 800: bölüm başlığı (`.sec-h h2`)
 * - titleMedium 18 Baloo 800: kart başlığı (`.card h3`)
 * - titleSmall 15.5 Baloo 800: satır başlığı (`.tile-tx b`)
 * - bodyLarge 15/1.45 Nunito: metin; bodyMedium 14.5; bodySmall 13 (`small`)
 * - labelLarge 16 Baloo 700: düğme; labelMedium 13 Nunito 800 (`.lbl`); labelSmall 12 Nunito 800 (`.badge`)
 */
@Composable
fun kresTypography(): Typography {
    val heading = headingFamily()
    val body = bodyFamily()
    val base = Typography()
    fun h(size: Float, line: Float, weight: FontWeight = FontWeight.ExtraBold) =
        TextStyle(fontFamily = heading, fontWeight = weight, fontSize = size.sp, lineHeight = (size * line).sp)
    fun b(size: Float, line: Float = 1.45f, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = body, fontWeight = weight, fontSize = size.sp, lineHeight = (size * line).sp)
    return Typography(
        displayLarge = base.displayLarge.copy(fontFamily = heading, fontWeight = FontWeight.ExtraBold),
        displayMedium = base.displayMedium.copy(fontFamily = heading, fontWeight = FontWeight.ExtraBold),
        displaySmall = h(42f, 1f),
        headlineLarge = h(34f, 1.04f),
        headlineMedium = h(28f, 1f),
        headlineSmall = h(22f, 1.1f),
        titleLarge = h(20f, 1.1f),
        titleMedium = h(18f, 1.1f),
        titleSmall = h(15.5f, 1.2f),
        bodyLarge = b(15f),
        bodyMedium = b(14.5f),
        bodySmall = b(13f, 1.35f),
        labelLarge = h(16f, 1f, FontWeight.Bold),
        labelMedium = b(13f, 1.3f, FontWeight.ExtraBold),
        labelSmall = b(12f, 1.3f, FontWeight.ExtraBold),
    )
}

/**
 * Material ölçeğinde karşılığı olmayan tasarım yazı stilleri. Aileler [MaterialTheme.typography] içinden alınır.
 */
object KresType {
    private val heading: FontFamily? @Composable @ReadOnlyComposable get() = MaterialTheme.typography.titleLarge.fontFamily
    private val body: FontFamily? @Composable @ReadOnlyComposable get() = MaterialTheme.typography.bodyLarge.fontFamily

    @Composable @ReadOnlyComposable
    private fun h(size: TextUnit, weight: FontWeight = FontWeight.ExtraBold, line: Float = 1.1f) =
        TextStyle(fontFamily = heading, fontWeight = weight, fontSize = size, lineHeight = (size.value * line).sp)

    @Composable @ReadOnlyComposable
    private fun b(size: TextUnit, weight: FontWeight = FontWeight.Normal, line: Float = 1.45f) =
        TextStyle(fontFamily = body, fontWeight = weight, fontSize = size, lineHeight = (size.value * line).sp)

    /** Fotoğrafsız yüzün baş harfleri (Baloo 800, dairenin ~%38'i). */
    @Composable @ReadOnlyComposable
    fun avatar(sizeDp: Int) = h((sizeDp * 0.38f).sp, line = 1f)

    /** Küçük başlık çubuğu (`.tb-t`, 19 Baloo 800). */
    val barTitle @Composable @ReadOnlyComposable get() = h(19.sp)

    /** Büyük başlığın üstündeki satır (`.hd-sub`, 14 Nunito 700). */
    val headerSub @Composable @ReadOnlyComposable get() = b(14.sp, FontWeight.Bold, 1.3f)

    /** İstatistik sayısı (`.stat b`, 28/1 Baloo 800). */
    val statValue @Composable @ReadOnlyComposable get() = h(28.sp, line = 1f)

    /** İstatistik etiketi (`.stat span`, 13 Nunito 700). */
    val statLabel @Composable @ReadOnlyComposable get() = b(13.sp, FontWeight.Bold, 1.3f)

    /** Çip (`.chip`, 14 Nunito 800). */
    val chip @Composable @ReadOnlyComposable get() = b(14.sp, FontWeight.ExtraBold, 1f)

    /** Sekme (`.tab`, 15 Baloo 800). */
    val tab @Composable @ReadOnlyComposable get() = h(15.sp, line = 1f)

    /** Küçük düğme (`.btn.sm`, 14 Baloo 700). */
    val buttonSmall @Composable @ReadOnlyComposable get() = h(14.sp, FontWeight.Bold, 1f)

    /** Bağlantı (`.link`, 14 Nunito 800). */
    val link @Composable @ReadOnlyComposable get() = b(14.sp, FontWeight.ExtraBold, 1.2f)

    /** Satır alt metni (`.tile-tx small`, 13.5 Nunito). */
    val tileSub @Composable @ReadOnlyComposable get() = b(13.5.sp, line = 1.35f)

    /** Not (`.note`, 12.5 Nunito). */
    val note @Composable @ReadOnlyComposable get() = b(12.5.sp, line = 1.4f)

    /** Hızlı işlem ve modül kartı yazısı (`.qa`, `.mod`, 12.5–13 Baloo 800). */
    val tileLabel @Composable @ReadOnlyComposable get() = h(13.sp, line = 1.15f)

    /** Hızlı işlem (`.qa`, 12.5 Baloo 800). */
    val quickLabel @Composable @ReadOnlyComposable get() = h(12.5.sp, line = 1.15f)

    /** Bildirim (`#toast`, 14.5 Nunito 800). */
    val toast @Composable @ReadOnlyComposable get() = b(14.5.sp, FontWeight.ExtraBold, 1.3f)

    /** Bulut yolu başlığı (`.tlc-x b`, 15 Baloo 800). */
    val pathTitle @Composable @ReadOnlyComposable get() = h(15.sp, line = 1.2f)

    /** Bulut yolu ayrıntısı (`.tlc-x span`, 12.5 Nunito). */
    val pathDetail @Composable @ReadOnlyComposable get() = b(12.5.sp, line = 1.2f)

    /** Bulut yolu saati (`.tlc-x small`, 13 Nunito 800). */
    val pathTime @Composable @ReadOnlyComposable get() = b(13.sp, FontWeight.ExtraBold, 1.2f)

    /** Giriş alanı yazısı (16 Nunito). */
    val field @Composable @ReadOnlyComposable get() = b(16.sp, line = 1.25f)

    /** Gün çipinin sayısı (`.day b`, 21/1 Baloo 800). */
    val dayNumber @Composable @ReadOnlyComposable get() = h(21.sp, line = 1f)

    /** Gün çipinin adı (`.day small`, 11.5 Nunito 700). */
    val dayName @Composable @ReadOnlyComposable get() = b(11.5.sp, FontWeight.Bold, 1.2f)

    /** Harf aralığı yok; tasarım `letter-spacing` kullanmaz. */
    val noTracking = 0.em
}
