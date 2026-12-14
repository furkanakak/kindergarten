package app.kres.app.ui.design.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut

private val Pill = RoundedCornerShape(percent = 50)

/**
 * Uzayan çubuk: [revealed] `false` iken boş; `true` olunca (ya da [fraction] değişince) 0'dan [fraction]'a yaylanarak
 * uzar (600 ms, [delayMillis] sonra). Ekran açılırken zaten [revealed] ise doğrudan son hâlinde çizilir; yalnızca
 * değişim oynar.
 *
 * Bağlanacağı yer: Anket sonuçları (oy verilince seçenek çubukları; sırayla `delayMillis = staggerDelay(i)`),
 * Aidat ilerleme çubuğu ([MotionProgress]).
 */
@Composable
fun GrowBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    revealed: Boolean = true,
    color: Color? = null,
    trackColor: Color? = null,
    height: Dp = 12.dp,
    delayMillis: Int = 0,
) {
    val t = LocalSekerBulut.current
    val reduce = rememberReduceMotion()
    val target = if (revealed) fraction.coerceIn(0f, 1f) else 0f
    val a = remember { Animatable(target) }
    LaunchedEffect(target, reduce) {
        if (a.value != target) a.animateTo(target, motionSpec(reduce, MotionDurations.Long, delayMillis))
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(target, 0f..1f) }
            .clip(Pill)
            .background(trackColor ?: t.surface2),
    ) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(a.value.coerceIn(0f, 1f)).clip(Pill).background(color ?: LocalBrand.current.brand))
    }
}

/**
 * Aidat ilerlemesi gibi ilerleme çubuğu: ilk çizimde 0'dan dolar, sonra her değişimde yeni değere uzar (600 ms).
 * Kit'teki `Progress` 1 sn sürer ve hareket azaltmayı dinlemez; hareketin anlam taşıdığı yerlerde bu kullanılır.
 */
@Composable
fun MotionProgress(fraction: Float, modifier: Modifier = Modifier, color: Color? = null) {
    val reduce = rememberReduceMotion()
    val target = fraction.coerceIn(0f, 1f)
    val a = remember { Animatable(if (reduce) target else 0f) }
    LaunchedEffect(target, reduce) { a.animateTo(target, motionSpec(reduce, MotionDurations.Long)) }
    Box(
        modifier
            .fillMaxWidth()
            .height(12.dp)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(target, 0f..1f) }
            .clip(Pill)
            .background(LocalSekerBulut.current.surface2),
    ) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(a.value.coerceIn(0f, 1f)).clip(Pill).background(color ?: LocalBrand.current.brand))
    }
}
