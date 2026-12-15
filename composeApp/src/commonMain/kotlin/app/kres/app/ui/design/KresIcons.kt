package app.kres.app.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kres.app.ui.theme.BrandColors
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.mix
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

/**
 * Şeker Bulut ikon seti (artifact `core.js` › `IC`). 24×24 çizimler:
 * - İki tonlu ikonlar: dolgu yolları ([fill]) modül renginin %32'siyle boyanır, bütün yollar ([fill] + [other] + [line])
 *   modül renginin %60'ı ile yazı renginin karışımıyla 2 kalınlıkta çizilir.
 * - Çizgi ikonları ([stroke]): içinde bulunduğu yazının renginde, 2.4 kalınlıkta.
 */
@Immutable
enum class KI(
    internal val fill: List<String> = emptyList(),
    internal val other: List<String> = emptyList(),
    internal val line: List<String> = emptyList(),
    internal val stroke: String? = null,
    internal val solid: Boolean = false,
) {
    Home(fill = listOf("M4 11 12 4l8 7v8.5a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 19.5z"), line = listOf("M10 21v-5.2h4V21")),
    Feed(fill = listOf("M6 4h12a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3z"), line = listOf("M4.2 16l4.8-4.5 4 3.5 2.5-2 4.4 3.7", cir(16.5, 8.5, 1.5))),
    Att(fill = listOf("M7 4.5h10a2 2 0 0 1 2 2V19a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6.5a2 2 0 0 1 2-2z"), line = listOf("M8.8 13.2l2.2 2.2 4.3-4.7"), other = listOf("M9.5 3h5v3h-5z")),
    Meal(fill = listOf("M3 11.5h18c0 5-4 8.5-9 8.5s-9-3.5-9-8.5z"), other = listOf("M9 3.5c-1.2 1.5 1.2 2.6 0 4.5M13.5 3.5c-1.2 1.5 1.2 2.6 0 4.5"), line = listOf("M7.2 14.4c1 1.4 2.4 2 4 2.1")),
    Sleep(fill = listOf("M19.5 14.6A8 8 0 1 1 9.4 4.5a6.4 6.4 0 0 0 10.1 10.1z"), other = listOf("M15 3.5h4l-4 4h4")),
    Med(fill = listOf("M5.6 11.4l5.8-5.8a4.1 4.1 0 0 1 5.8 5.8l-5.8 5.8a4.1 4.1 0 0 1-5.8-5.8z"), line = listOf("M8.5 8.6l5.8 5.8")),
    Vac(fill = listOf("M14.2 5.2l4.6 4.6-8.6 8.6-4.6.9.9-4.6z"), other = listOf("M16.6 2.8l4.6 4.6M18.9 5.1l-2.3 2.3", "M6.5 17.5l-3 3"), line = listOf("M10.8 8.6l1.6 1.6M8.6 10.8l1.6 1.6")),
    Bus(fill = listOf("M6 4h12a2.5 2.5 0 0 1 2.5 2.5V17h-17V6.5A2.5 2.5 0 0 1 6 4z"), line = listOf("M3.5 11h17", "M7 14.2h.01M17 14.2h.01"), other = listOf(cir(7.5, 19.3, 1.7), cir(16.5, 19.3, 1.7))),
    Msg(fill = listOf("M5 4.5h14a2 2 0 0 1 2 2V15a2 2 0 0 1-2 2h-7l-4.5 3.5V17H5a2 2 0 0 1-2-2V6.5a2 2 0 0 1 2-2z"), line = listOf("M7.5 9.5h9M7.5 12.8h5.5")),
    Ann(fill = listOf("M3.5 9.8h3.2l9.3-5.3v15l-9.3-5.3H3.5z"), other = listOf("M7 14.4l1.4 5.6h2.6l-1.2-5", "M19 9.2c1.2 1.7 1.2 3.9 0 5.6")),
    Cal(fill = listOf("M6 5h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z"), line = listOf("M4 10h16", "M8.5 14h.01M12 14h.01M15.5 14h.01M8.5 17.2h.01M12 17.2h.01"), other = listOf("M8.5 3v4M15.5 3v4")),
    Event(fill = listOf("M12 3a5.5 6.3 0 0 1 5.5 6.3c0 3.6-2.5 6.4-5.5 6.4s-5.5-2.8-5.5-6.4A5.5 6.3 0 0 1 12 3z"), other = listOf("M12 15.7l-1.1 1.6h2.2zM12 17.3c0 2-1.6 2.4-.8 4.2"), line = listOf("M9.6 7.6c.4-1 1.1-1.6 2-1.9")),
    Gal(fill = listOf("M8 7.5h11a2 2 0 0 1 2 2V18a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V9.5a2 2 0 0 1 2-2z"), other = listOf("M6 16.5H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h8.5a2 2 0 0 1 2 2v1.5"), line = listOf("M6.5 18l4-3.5 3 2.5 2.5-2 4.5 3.5", cir(16.0, 11.2, 1.1))),
    Poll(fill = listOf("M5 4h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z"), line = listOf("M8 16.5v-4M12 16.5V8M16 16.5v-6")),
    Fee(fill = listOf("M4 7.5h15a2 2 0 0 1 2 2V18a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8.5a1 1 0 0 1 1-1z"), other = listOf("M4.5 7.5 15 4.1a1.5 1.5 0 0 1 2 1.4v2"), line = listOf("M21 11.2h-3.5a2.3 2.3 0 0 0 0 4.6H21", "M17.6 13.5h.01")),
    Bell(fill = listOf("M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 2h-15z"), other = listOf("M10 20.8a2.1 2.1 0 0 0 4 0", "M12 3v2")),
    Gear(fill = listOf(gearPath()), line = listOf(cir(12.0, 12.0, 3.0))),
    Child(fill = listOf(cir(12.0, 12.0, 8.5)), line = listOf("M9 10.6h.01M15 10.6h.01", "M8.8 14.3c1.7 2 4.7 2 6.4 0")),
    Cam(fill = listOf("M4 8h3l1.5-2.2h7L17 8h3a1 1 0 0 1 1 1v9.2a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1z"), line = listOf(cir(12.0, 13.4, 3.4))),
    Video(fill = listOf("M4 7h10a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2z", "M16 10.5l5.5-3.2v9.4L16 13.5z"), line = listOf("M5.5 10.5h3")),
    Heart(fill = listOf("M12 20s-7.8-4.7-7.8-10.2A4.3 4.3 0 0 1 12 7.2a4.3 4.3 0 0 1 7.8 2.6C19.8 15.3 12 20 12 20z")),
    Doc(fill = listOf("M6 3h8l5 5v11a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z"), line = listOf("M8 13h8M8 16.5h5"), other = listOf("M14 3v5h5")),
    News(fill = listOf("M4 5h13v13a2 2 0 0 0 2 2H6a2 2 0 0 1-2-2z"), other = listOf("M17 9h3v9a2 2 0 0 1-4 0"), line = listOf("M7 8.5h7M7 12h7M7 15.5h4")),
    Health(fill = listOf("M12 3l7.5 3v5.5c0 4.6-3.2 8-7.5 9.5-4.3-1.5-7.5-4.9-7.5-9.5V6z"), line = listOf("M12 8.5v7M8.5 12h7")),
    User(fill = listOf(cir(12.0, 8.0, 4.0), "M4.5 20.5a7.5 6 0 0 1 15 0z")),
    Users(fill = listOf(cir(9.0, 8.5, 3.5), "M2.5 20a6.5 5.5 0 0 1 13 0z"), other = listOf("M16 5.2a3.3 3.3 0 0 1 0 6.5", "M18 14.6c2 .8 3.5 2.6 3.5 5.4")),
    Phone(fill = listOf("M6.5 3.5h3l1.6 4.2-2.2 1.6a11 11 0 0 0 5.8 5.8l1.6-2.2 4.2 1.6v3a2 2 0 0 1-2.2 2A16.5 16.5 0 0 1 4.5 5.7a2 2 0 0 1 2-2.2z")),
    Lock(fill = listOf("M6 10.5h12a1.5 1.5 0 0 1 1.5 1.5v7.5A1.5 1.5 0 0 1 18 21H6a1.5 1.5 0 0 1-1.5-1.5V12A1.5 1.5 0 0 1 6 10.5z"), other = listOf("M8 10.5V8a4 4 0 0 1 8 0v2.5"), line = listOf("M12 14.5v2.5")),
    Pick(fill = listOf(cir(8.0, 6.5, 2.6), "M3.5 20v-5.2a4.5 4.5 0 0 1 9 0V20z", cir(17.0, 10.5, 2.0), "M14 20v-3a3 3 0 0 1 6 0v3z"), other = listOf("M12.5 15.6h2")),
    Chart(fill = listOf("M5 13h3.2v7H5zM10.4 8h3.2v12h-3.2zM15.8 11h3.2v9h-3.2z"), other = listOf("M3 20.8h18")),
    Form(fill = listOf("M5 4h10a2 2 0 0 1 2 2v4.5L11 19l-.5 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z"), other = listOf("M19.6 9.9l1.5 1.5-7.4 7.4-2.3.8.8-2.3z"), line = listOf("M6.5 8.5h7M6.5 12h5")),
    Okay(fill = listOf(cir(12.0, 12.0, 8.5)), line = listOf("M8.2 12.4l2.6 2.6 5-5.4")),
    Tmpl(fill = listOf("M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8z"), other = listOf("M18.5 15l.7 2 2 .7-2 .7-.7 2-.7-2-2-.7 2-.7z")),
    Send(fill = listOf("M3.5 11.5 20 4l-5.5 16.5-3.2-6.8z"), line = listOf("M11.3 13.7 20 4")),
    Clock(fill = listOf(cir(12.0, 12.0, 8.5)), line = listOf("M12 7.5V12l3 2")),
    Star(fill = listOf("M12 3.5l2.6 5.3 5.8.8-4.2 4.1 1 5.8L12 16.8l-5.2 2.7 1-5.8L3.6 9.6l5.8-.8z")),
    Menu(fill = listOf("M4 4h6.5v6.5H4zM13.5 4H20v6.5h-6.5zM4 13.5h6.5V20H4z"), other = listOf(cir(16.75, 16.75, 3.25))),
    /** Ders programı: açık kitap. */
    Book(fill = listOf("M3.5 5.5c2.9-1.2 5.8-1 8.5.9v13.3c-2.7-1.9-5.6-2.1-8.5-.9z", "M20.5 5.5c-2.9-1.2-5.8-1-8.5.9v13.3c2.7-1.9 5.6-2.1 8.5-.9z"), line = listOf("M6 9.6c1.4-.4 2.7-.2 3.8.4M6 13c1.4-.4 2.7-.2 3.8.4")),

    // Çizgi ikonları
    Back(stroke = "M15 5l-7 7 7 7"),
    Chev(stroke = "M9 5l7 7-7 7"),
    Plus(stroke = "M12 5v14M5 12h14"),
    /** Hızlı işlemler (Bugün'ün yuvarlak düğmesi): halka içinde şimşek; "+" yalnız yeni bir şey oluşturmak içindir. */
    Quick(stroke = cir(12.0, 12.0, 9.0) + "M13.2 6.8 9.3 12.6h3.4l-1.9 4.6 3.9-5.8h-3.4z"),
    X(stroke = "M6 6l12 12M18 6 6 18"),
    Check(stroke = "M5 12.5l4.5 4.5L19 7"),
    Search(stroke = cir(11.0, 11.0, 6.0) + "M15.5 15.5 20 20"),
    More(stroke = "M5 12h.01M12 12h.01M19 12h.01"),
    Tri(stroke = "M8 5.5v13l11-6.5z", solid = true),
    Rarr(stroke = "M5 12h14M13 6l6 6-6 6"),
    Larr(stroke = "M19 12H5M11 6l-6 6 6 6"),
    Uarr(stroke = "M12 19V5M6 11l6-6 6 6"),
    Darr(stroke = "M12 5v14M6 13l6 6 6-6"),
    Edit(stroke = "M4 20h4L19 9l-4-4L4 16z"),
    Down(stroke = "M12 4v11M7 10l5 5 5-5M5 20h14"),
    Out(stroke = "M10 4H6a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h4M15 8l4 4-4 4M19 12H9"),
    Pause(stroke = "M8 5v14M16 5v14"),
    Eye(stroke = "M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z" + cir(12.0, 12.0, 3.0)),
    Filter(stroke = "M4 6h16M7 12h10M10 18h4"),
    Trash(stroke = "M5 7h14M10 7V4h4v3M7 7l1 13h8l1-13"),
    ;

    val isLine: Boolean get() = stroke != null
}

/** Artifact'teki `CIR(x,y,r)`: iki yay ile tam daire. */
private fun cir(x: Double, y: Double, r: Double): String {
    fun n(v: Double) = if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()
    return "M${n(x)} ${n(y)}m-${n(r)} 0a${n(r)} ${n(r)} 0 1 0 ${n(2 * r)} 0a${n(r)} ${n(r)} 0 1 0 -${n(2 * r)} 0"
}

/** Artifact'teki `gearP`: 32 köşeli dişli. */
private fun gearPath(): String = buildString {
    for (i in 0 until 32) {
        val r = if (i % 4 < 2) 9.3 else 7.2
        val a = (i + 0.5) * PI / 16
        append(if (i == 0) "M" else "L")
        append(round((12 + r * cos(a)) * 100) / 100).append(' ').append(round((12 + r * sin(a)) * 100) / 100)
    }
    append('z')
}

/**
 * Modül renkleri (artifact `revise.js` › `RC`): her modülün ikonu, kart zemini ve ekran başlığı aynı renktedir.
 * Marka rengini kullananlar (ana sayfa, mesaj, gönder, kişi) kurumun renginde görünür.
 */
object ModuleColors {
    private val fixed: Map<KI, Color> = mapOf(
        KI.Health to Color(0xFFEF5A7A), KI.Heart to Color(0xFFEF5A7A),
        KI.Event to Color(0xFFFF7EB6), KI.Video to Color(0xFFFF7EB6),
        KI.Poll to Color(0xFFC26BE8), KI.Tmpl to Color(0xFFC26BE8), KI.Med to Color(0xFFDA77F2),
        KI.Sleep to Color(0xFF8C7BFF), KI.Lock to Color(0xFF8C7BFF), KI.Gear to Color(0xFF8C7BFF),
        KI.Cal to Color(0xFF5B7CFA), KI.Chart to Color(0xFF5B7CFA), KI.Book to Color(0xFF5B7CFA),
        KI.News to Color(0xFF3FA9F5), KI.Cam to Color(0xFF3FA9F5), KI.Clock to Color(0xFF3FA9F5),
        KI.Gal to Color(0xFF22C1D6), KI.Feed to Color(0xFF22C1D6),
        KI.Okay to Color(0xFF23BFA0), KI.Vac to Color(0xFF23BFA0),
        KI.Att to Color(0xFF4CCB7A), KI.Users to Color(0xFF4CCB7A), KI.Phone to Color(0xFF4CCB7A),
        KI.Fee to Color(0xFF7BC043), KI.Doc to Color(0xFF9AAE3E),
        KI.Child to Color(0xFFFFB020), KI.Star to Color(0xFFFFB020), KI.Bell to Color(0xFFFFB020),
        KI.Bus to Color(0xFFFF9A1F), KI.Meal to Color(0xFFFF7B47), KI.Form to Color(0xFFFF7B47),
        KI.Pick to Color(0xFFFF8F73), KI.Menu to Color(0xFFFF8F73), KI.Ann to Color(0xFFE0A458),
    )

    /** İkonun modül rengi; listede olmayanlar (ana sayfa, mesaj, gönder, kişi) kurum renginde. */
    fun of(icon: KI, brand: BrandColors): Color = fixed[icon] ?: brand.brand
}

private val pathCache = HashMap<String, Path>()

private fun path(d: String): Path = pathCache.getOrPut(d) { PathParser().parsePathString(d).toPath() }

/**
 * Bir Şeker Bulut ikonu. İki tonlu ikonlar [color] (verilmezse modül rengi) ile, çizgi ikonları [tint] (verilmezse
 * içinde bulunduğu yazının rengi) ile çizilir. [desaturate] seçili olmayan alt menü ikonları içindir
 * (`saturate(.35)`), [alpha] ile birlikte kullanılır.
 */
@Composable
fun KIcon(
    icon: KI,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    color: Color? = null,
    tint: Color = LocalContentColor.current,
    contentDescription: String? = null,
    desaturate: Float = 1f,
) {
    val brand = LocalBrand.current
    val tokens = brand.tokens
    val base = color ?: ModuleColors.of(icon, brand)
    val col = if (desaturate < 1f) base.saturate(desaturate) else base
    val semantics = if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier
    Canvas(modifier.size(size).then(semantics)) {
        val k = this.size.minDimension / 24f
        scale(k, k, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            val strokeLine = icon.stroke
            if (strokeLine != null) {
                val p = path(strokeLine)
                if (icon.solid) drawPath(p, tint, style = Fill)
                drawPath(p, tint, style = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            } else {
                val edge = mix(col, 0.6f, tokens.ink)
                icon.fill.forEach { drawPath(path(it), col.copy(alpha = col.alpha * 0.32f), style = Fill) }
                val stroke = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                (icon.fill + icon.other + icon.line).forEach { drawPath(path(it), edge, style = stroke) }
            }
        }
    }
}

/** CSS `saturate(s)` (W3C filtre matrisi). */
internal fun Color.saturate(s: Float): Color {
    val r = red; val g = green; val b = blue
    return Color(
        red = ((0.213f + 0.787f * s) * r + (0.715f - 0.715f * s) * g + (0.072f - 0.072f * s) * b).coerceIn(0f, 1f),
        green = ((0.213f - 0.213f * s) * r + (0.715f + 0.285f * s) * g + (0.072f - 0.072f * s) * b).coerceIn(0f, 1f),
        blue = ((0.213f - 0.213f * s) * r + (0.715f - 0.715f * s) * g + (0.072f + 0.928f * s) * b).coerceIn(0f, 1f),
        alpha = alpha,
    )
}

/** Ekranın modül rengi (artifact `SMOD`): başlık zemini bu renkten açılır. */
@Composable
fun moduleColor(icon: KI): Color = ModuleColors.of(icon, LocalBrand.current)

