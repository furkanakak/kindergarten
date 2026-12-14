package app.kres.app.ui.design

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Boyaya Gauss bulanıklığı ekler (CSS gölgesinin `blur` değeri; sigma = blur / 2). Platforma göre çizilir. */
internal expect fun Paint.applyBlur(sigmaPx: Float)

/**
 * CSS `box-shadow: x y blur spread color` ile birebir dış gölge. Material `shadow` ışık modelini kullanır ve
 * tasarımdaki eksi `spread` ile renkli gölgeleri veremez; bu yüzden gölge burada kendimiz çizilir.
 */
fun Modifier.boxShadow(
    shape: Shape,
    color: Color,
    blur: Dp,
    offsetY: Dp = 0.dp,
    spread: Dp = 0.dp,
    offsetX: Dp = 0.dp,
): Modifier = drawBehind {
    if (color.alpha == 0f) return@drawBehind
    val s = spread.toPx()
    val w = size.width + 2 * s
    val h = size.height + 2 * s
    if (w <= 0f || h <= 0f) return@drawBehind
    val outline = shape.createOutline(Size(w, h), layoutDirection, this)
    val paint = Paint().apply {
        this.color = color
        if (blur > 0.dp) applyBlur(blur.toPx() / 2f)
    }
    translate(offsetX.toPx() - s, offsetY.toPx() - s) {
        drawIntoCanvas { it.drawOutline(outline, paint) }
    }
}

/** Kart, kutucuk ve modül gölgesi (`--sh`: `0 12px 26px -16px`). */
fun Modifier.cardShadow(shape: Shape, color: Color): Modifier =
    boxShadow(shape, color, blur = 26.dp, offsetY = 12.dp, spread = (-16).dp)

