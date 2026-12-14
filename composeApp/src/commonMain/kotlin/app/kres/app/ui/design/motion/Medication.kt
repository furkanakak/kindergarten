package app.kres.app.ui.design.motion

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KresEase
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut

private val Pill = RoundedCornerShape(percent = 50)

/**
 * İlaç "Verildi" düğmesi: [done] `false` iken marka renkli hap düğme ([text]); basılıp [done] `true` olunca düğme
 * daralarak yeşil yuvarlağa döner ve içinde tik belirir (450 ms). Tik hâlinde tıklanamaz.
 *
 * Bağlanacağı yer: İlaç ekranında her satırın sağı (verildi işaretlenince). [doneLabel] ekran okuyucu içindir.
 */
@Composable
fun MorphTickButton(
    text: String,
    done: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    doneLabel: String = text,
    enabled: Boolean = true,
    height: Dp = 40.dp,
) {
    val t = LocalSekerBulut.current
    val brand = LocalBrand.current
    val reduce = rememberReduceMotion()
    val m by animateFloatAsState(if (done) 1f else 0f, motionSpec(reduce, MotionDurations.Medium))
    val bg by animateColorAsState(if (done) t.ok else brand.brand, motionSpec(reduce, MotionDurations.Short))
    // Yazının genişliği bilinmediği için en az genişlik daraltılır; içerik yer değiştirdikçe kutu kendini küçültür.
    val minW by animateDpAsState(if (done) height else 96.dp, motionSpec(reduce, MotionDurations.Medium))
    Box(
        modifier
            .height(height)
            .widthIn(min = minW)
            .then(if (done) Modifier.width(minW) else Modifier)
            .clip(Pill)
            .background(bg)
            .semantics { if (done) { contentDescription = doneLabel; stateDescription = doneLabel } }
            .clickable(enabled = enabled && !done, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (done) 0.dp else 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (m < 0.5f) {
            Text(text, style = KresType.buttonSmall, color = brand.onBrand, maxLines = 1, modifier = Modifier.graphicsLayer { alpha = 1f - m * 2f })
        } else {
            KIcon(
                KI.Check,
                size = height * 0.6f,
                tint = Color.White,
                modifier = Modifier.graphicsLayer {
                    val s = (m - 0.5f) * 2f
                    scaleX = s; scaleY = s; alpha = s.coerceIn(0f, 1f)
                },
            )
        }
    }
}

/**
 * Satırın sol kenarında yeşil şerit: [done] `true` olunca yukarıdan aşağı uzar (450 ms). "Kapanan" satırı gösterir.
 * Bağlanacağı yer: İlaç satırı (verildi), istenirse Teslim satırı.
 */
fun Modifier.doneStripe(done: Boolean, color: Color? = null, width: Dp = 5.dp, verticalInset: Dp = 0.dp): Modifier = composed {
    val t = LocalSekerBulut.current
    val reduce = rememberReduceMotion()
    val f = remember { Animatable(if (done) 1f else 0f) }
    OnChange(done) { on -> f.animateTo(if (on) 1f else 0f, motionSpec(reduce, MotionDurations.Medium)) }
    val c = color ?: t.ok
    drawWithContent {
        drawContent()
        val p = f.value.coerceIn(0f, 1f)
        if (p > 0f) {
            val w = width.toPx()
            val inset = verticalInset.toPx()
            drawRoundRect(c, Offset(0f, inset), Size(w, (size.height - 2 * inset) * p), CornerRadius(w / 2, w / 2))
        }
    }
}

/**
 * LazyColumn öğesinin yer değiştirmesini yaylı yapar (ör. verilen ilaç listenin altına kayınca). Öğeye `key`
 * verilmelidir: `items(list, key = { it.id }) { Row(motionItem()) }`. Hareket azaltılmışsa anında yerleşir.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LazyItemScope.motionItem(modifier: Modifier = Modifier): Modifier {
    val reduce = rememberReduceMotion()
    return if (reduce) modifier.animateItem(fadeInSpec = null, placementSpec = null, fadeOutSpec = null)
    else modifier.animateItem(
        fadeInSpec = tween(MotionDurations.Short),
        placementSpec = tween(MotionDurations.Long, easing = KresEase),
        fadeOutSpec = tween(MotionDurations.Short),
    )
}

/** Yapılmamışlar üstte, yapılanlar altta; kendi içlerinde sıra korunur. İlaç listesini sıralamak için. */
fun <T> List<T>.pendingFirst(isDone: (T) -> Boolean): List<T> = sortedBy { if (isDone(it)) 1 else 0 }
