package app.kres.app.ui.lessonplan

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.mix
import app.kres.shared.i18n.LessonPlanText
import app.kres.shared.model.LessonArea

/*
 * Ders alanlarının rengi ve ikonu. Renkler Şeker Bulut modül paletinden (bkz. ModuleColors); ikonlar aynı iki tonlu
 * çizim kuralıyla: dolgu rengin %32'si, çizgiler rengin %60'ı ile yazı renginin karışımı, 2 kalınlıkta.
 */

/** Alanın paletteki rengi. */
fun LessonArea.color(): Color = when (this) {
    LessonArea.LANGUAGE -> Color(0xFF3FA9F5)
    LessonArea.ART -> Color(0xFFFF7EB6)
    LessonArea.MUSIC -> Color(0xFFC26BE8)
    LessonArea.PLAY -> Color(0xFFFFB020)
    LessonArea.SCIENCE -> Color(0xFF22C1D6)
    LessonArea.MATH -> Color(0xFF5B7CFA)
    LessonArea.MOVEMENT -> Color(0xFF4CCB7A)
    LessonArea.DRAMA -> Color(0xFFFF7B47)
    LessonArea.VALUES -> Color(0xFFEF5A7A)
    LessonArea.OTHER -> Color(0xFF9AAE3E)
}

/** Alanın dil paketindeki adı. */
val LessonArea.label: String get() = LessonPlanText.area(this)()

private class AreaArt(val fill: List<String>, val line: List<String> = emptyList())

private fun cir(x: Double, y: Double, r: Double) = "M$x ${y}m-$r 0a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 -${2 * r} 0"

private fun LessonArea.art(): AreaArt = when (this) {
    // Konuşma balonu ve "A" harfi.
    LessonArea.LANGUAGE -> AreaArt(
        listOf("M5 4.5h14a2 2 0 0 1 2 2V15a2 2 0 0 1-2 2h-7l-4.5 3.5V17H5a2 2 0 0 1-2-2V6.5a2 2 0 0 1 2-2z"),
        listOf("M9.2 13.6l2.8-6.4 2.8 6.4M10.3 11.3h3.4"),
    )
    // Boya paleti.
    LessonArea.ART -> AreaArt(
        listOf("M12 3.5a8.5 8.5 0 0 0 0 17c1.5 0 2.1-1 1.6-2.2-.5-1.2.4-2.4 1.7-2.4H18a2.7 2.7 0 0 0 2.5-3A8.5 8.5 0 0 0 12 3.5z"),
        listOf(cir(8.0, 10.5, 1.1), cir(11.5, 7.5, 1.1), cir(15.5, 9.0, 1.1)),
    )
    // Nota.
    LessonArea.MUSIC -> AreaArt(listOf(cir(7.5, 17.0, 2.8), cir(16.5, 15.0, 2.8)), listOf("M10.3 17V6.5l9-2v10.5", "M10.3 9.5l9-2"))
    // Üç oyun bloğu.
    LessonArea.PLAY -> AreaArt(listOf("M3.5 13h7.5v7.5H3.5z", "M13 13h7.5v7.5H13z", "M8.25 3.5h7.5V11h-7.5z"))
    // Deney şişesi.
    LessonArea.SCIENCE -> AreaArt(listOf("M10 3.5h4v6l5.2 8.6a2 2 0 0 1-1.7 3H6.5a2 2 0 0 1-1.7-3L10 9.5z"), listOf("M8.5 3.5h7", "M7.6 15h8.8"))
    // Hesap tahtası: artı, eşittir.
    LessonArea.MATH -> AreaArt(
        listOf("M6 4h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z"),
        listOf("M7.5 9h4M9.5 7v4", "M13.5 8h3M13.5 10h3", "M7.8 14.2l3 3M10.8 14.2l-3 3", "M13.5 15.7h3"),
    )
    // Koşan çocuk.
    LessonArea.MOVEMENT -> AreaArt(listOf(cir(14.5, 5.0, 2.3)), listOf("M8.5 10.5l3.5-2.5 3.5 1.2 2 3.3", "M12 8l-1.6 6.5 3 2.6V21.5", "M10.4 14.5L7 20.5"))
    // Gülen maske.
    LessonArea.DRAMA -> AreaArt(listOf("M5 4.5h14V11a7 7 0 0 1-14 0z"), listOf("M8.6 9.6h1.8M13.6 9.6h1.8", "M9 13.5c1.7 1.8 4.3 1.8 6 0"))
    // Kalp.
    LessonArea.VALUES -> AreaArt(listOf("M12 20s-7.8-4.7-7.8-10.2A4.3 4.3 0 0 1 12 7.2a4.3 4.3 0 0 1 7.8 2.6C19.8 15.3 12 20 12 20z"))
    // Yıldız.
    LessonArea.OTHER -> AreaArt(listOf("M12 3.5l2.6 5.3 5.8.8-4.2 4.1 1 5.8L12 16.8l-5.2 2.7 1-5.8L3.6 9.6l5.8-.8z"))
}

private val cache = HashMap<String, Path>()

private fun path(d: String): Path = cache.getOrPut(d) { PathParser().parsePathString(d).toPath() }

/** Alanın iki tonlu ikonu. Süsleme: ekran okuyucu alanın adını satırın metninden okur. */
@Composable
fun LessonAreaIcon(area: LessonArea, size: Dp = 24.dp, modifier: Modifier = Modifier) {
    val ink = LocalBrand.current.tokens.ink
    val col = area.color()
    val art = area.art()
    Canvas(modifier.size(size)) {
        val k = this.size.minDimension / 24f
        scale(k, k, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            val edge = mix(col, 0.6f, ink)
            art.fill.forEach { drawPath(path(it), col.copy(alpha = 0.32f), style = Fill) }
            val stroke = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            (art.fill + art.line).forEach { drawPath(path(it), edge, style = stroke) }
        }
    }
}

/** Satırın solundaki ikon kutusu: alanın renginin %16'sı zeminde. */
@Composable
fun LessonAreaBadge(area: LessonArea, box: Dp = 44.dp, icon: Dp = 26.dp) {
    val t = LocalSekerBulut.current
    Box(
        Modifier.size(box).background(mix(area.color(), 0.16f, t.surface), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center,
    ) { LessonAreaIcon(area, size = icon) }
}
