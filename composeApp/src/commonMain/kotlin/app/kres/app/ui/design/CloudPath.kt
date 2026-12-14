package app.kres.app.ui.design

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.compositeOver

/** Bulut yolunda bir durak: saat, ne olduğu, isteğe bağlı ayrıntı ve durağın modül rengi. */
data class PathStep(val time: String, val title: String, val detail: String? = null, val color: Color)

/**
 * "Bulut yolu" zaman çizelgesi: günün olayları soldan saatleriyle, ortada her durak için küçük bir bulut ve duraklar
 * arasında kesik kesik bir yol. Son durakta yol biter.
 */
@Composable
fun CloudPath(steps: List<PathStep>, modifier: Modifier = Modifier) {
    val tokens = LocalSekerBulut.current
    Column(modifier.fillMaxWidth()) {
        steps.forEachIndexed { index, step ->
            val last = index == steps.lastIndex
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Text(
                    step.time,
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.muted,
                    modifier = Modifier.width(48.dp).padding(top = 6.dp),
                )
                Column(
                    Modifier
                        .width(34.dp)
                        .fillMaxHeight()
                        .drawBehind {
                            val x = size.width / 2
                            val nodeY = 15.dp.toPx()
                            if (!last) {
                                drawLine(
                                    color = step.color.copy(alpha = 0.45f),
                                    start = Offset(x, nodeY + 10.dp.toPx()),
                                    end = Offset(x, size.height + nodeY - 6.dp.toPx()),
                                    strokeWidth = 2.5.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 7.dp.toPx())),
                                )
                            }
                            drawCloud(Offset(x, nodeY), step.color.copy(alpha = 0.32f).compositeOver(Color.White), step.color)
                        },
                ) {}
                Column(Modifier.weight(1f).padding(top = 4.dp, bottom = if (last) 0.dp else 14.dp)) {
                    Text(step.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = tokens.ink)
                    step.detail?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = tokens.muted)
                    }
                }
            }
        }
    }
}

/** Üç daireden küçük bir bulut: dolgu açık ton, altında koyu tondan ince bir gölge. */
private fun DrawScope.drawCloud(center: Offset, fill: Color, edge: Color) {
    val r = 5.5.dp.toPx()
    val puffs = listOf(
        Offset(center.x - r * 0.95f, center.y + r * 0.35f) to r,
        Offset(center.x + r * 0.95f, center.y + r * 0.35f) to r,
        Offset(center.x, center.y - r * 0.35f) to r * 1.2f,
    )
    puffs.forEach { (c, radius) -> drawCircle(edge.copy(alpha = 0.5f), radius, c + Offset(0f, 1.5.dp.toPx())) }
    puffs.forEach { (c, radius) -> drawCircle(fill, radius, c) }
}
