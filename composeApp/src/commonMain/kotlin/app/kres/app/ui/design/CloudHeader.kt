package app.kres.app.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.compositeOver

/**
 * Şeker Bulut başlık zemini: marka renginin açık tonunda, alt köşeleri yuvarlak bir bant; sağ üstte beyaz bulutlar,
 * küçük renkli noktalar ve bir yıldız. İçerik (başlık, geri düğmesi) bunun üstüne yerleşir.
 */
@Composable
fun CloudBackdrop(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val brand = MaterialTheme.colorScheme.primary
    val tint = brand.copy(alpha = 0.16f).compositeOver(MaterialTheme.colorScheme.background)
    val tokens = LocalSekerBulut.current
    Box(modifier.clip(RoundedCornerShape(bottomStart = 34.dp, bottomEnd = 34.dp)).background(tint)) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            cloud(Offset(w * 0.80f, h * 0.20f), h * 0.32f, Color.White.copy(alpha = 0.9f))
            cloud(Offset(w * 0.58f, h * 0.70f), h * 0.20f, Color.White.copy(alpha = 0.55f))
            cloud(Offset(w * 0.96f, h * 0.78f), h * 0.18f, Color.White.copy(alpha = 0.7f))
            drawCircle(tokens.c2, radius = 3.dp.toPx(), center = Offset(w * 0.52f, h * 0.18f))
            drawCircle(tokens.c1, radius = 2.5.dp.toPx(), center = Offset(w * 0.93f, h * 0.48f))
            drawCircle(tokens.c3.copy(alpha = 0.6f), radius = 3.5.dp.toPx(), center = Offset(w * 0.40f, h * 0.88f))
            sparkle(Offset(w * 0.86f, h * 0.10f), 5.dp.toPx(), tokens.c2)
        }
        content()
    }
}

/** Yumuşak bir bulut: üç daire ve yassı bir taban. */
private fun DrawScope.cloud(center: Offset, r: Float, color: Color) {
    drawCircle(color, r * 0.62f, center + Offset(-r * 0.55f, r * 0.12f))
    drawCircle(color, r * 0.82f, center + Offset(0f, -r * 0.1f))
    drawCircle(color, r * 0.58f, center + Offset(r * 0.62f, r * 0.16f))
    drawRoundRect(
        color,
        topLeft = center + Offset(-r * 1.1f, r * 0.1f),
        size = androidx.compose.ui.geometry.Size(r * 2.25f, r * 0.62f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(r * 0.31f),
    )
}

/** Dört köşeli küçük yıldız. */
private fun DrawScope.sparkle(c: Offset, r: Float, color: Color) {
    val p = Path().apply {
        moveTo(c.x, c.y - r)
        lineTo(c.x + r * 0.3f, c.y - r * 0.3f); lineTo(c.x + r, c.y); lineTo(c.x + r * 0.3f, c.y + r * 0.3f)
        lineTo(c.x, c.y + r); lineTo(c.x - r * 0.3f, c.y + r * 0.3f); lineTo(c.x - r, c.y); lineTo(c.x - r * 0.3f, c.y - r * 0.3f)
        close()
    }
    drawPath(p, color)
}
