package app.kres.app.ui.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp

/**
 * Alt sayfanın arkasındaki ekranın bulanıklığı (`.sh-bd`: `backdrop-filter: blur(12px) saturate(1.4)`).
 *
 * Alt sayfa ayrı bir pencerede (Android) ya da katmanda (masaüstü, iOS) açıldığından arkasındaki ekranı kendisi
 * bulanıklaştıramaz; bunun yerine uygulamanın kökü, açık alt sayfaların ilerlemesine göre bulanıklaşır ve doygunluğu
 * artar. Karartmayı (`rgba(20,16,40,.25)`) alt sayfa kendisi çizer. Android 12 öncesinde `RenderEffect` olmadığından
 * yalnızca karartma görünür.
 */
@Stable
class BackdropState {
    private val levels = mutableStateMapOf<Any, Float>()

    /** 0 (kapalı) … 1 (alt sayfa tam açık). Çizim aşamasında okunur; ekran yeniden oluşturulmaz. */
    val level: Float get() = levels.values.maxOrNull() ?: 0f

    internal fun set(key: Any, value: Float) {
        if (value <= 0f) levels.remove(key) else levels[key] = value
    }

    internal fun remove(key: Any) {
        levels.remove(key)
    }
}

val LocalBackdrop = staticCompositionLocalOf<BackdropState?> { null }

/** CSS `blur(12px)`. */
private val BackdropBlur = 12.dp

/** CSS `saturate(1.4)`. */
private const val BackdropSaturation = 1.4f

/** Uygulamanın kökü: içeriği, açık alt sayfa varken bulanıklaştırır; boş yere dokununca odağı bırakır ([clearFocusOnTap]). */
@Composable
fun BackdropHost(content: @Composable () -> Unit) {
    val state = remember { BackdropState() }
    CompositionLocalProvider(LocalBackdrop provides state) {
        Box(
            Modifier
                .fillMaxSize()
                // Boş yere dokununca yazı alanı odağı bırakır, klavye kapanır (tüm ekranlar için bir kez).
                .clearFocusOnTap()
                .graphicsLayer {
                    val p = state.level
                    val r = BackdropBlur.toPx() * p
                    renderEffect = if (r > 0.5f) BlurEffect(r, r, TileMode.Clamp) else null
                }
                .drawWithContent {
                    val p = state.level
                    if (p <= 0f) {
                        drawContent()
                    } else {
                        val paint = Paint().apply {
                            colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1f + (BackdropSaturation - 1f) * p) })
                        }
                        drawIntoCanvas { canvas ->
                            canvas.saveLayer(Rect(0f, 0f, size.width, size.height), paint)
                            drawContent()
                            canvas.restore()
                        }
                    }
                },
        ) { content() }
    }
}

/** Alt sayfa açıklığını ([progress], 0…1) arka plana bildirir; sayfa kaldırılınca kaydı siler. */
@Composable
internal fun ReportBackdrop(progress: () -> Float) {
    val backdrop = LocalBackdrop.current ?: return
    val key = remember { Any() }
    LaunchedEffect(backdrop) { snapshotFlow { progress() }.collect { backdrop.set(key, it.coerceIn(0f, 1f)) } }
    DisposableEffect(backdrop) { onDispose { backdrop.remove(key) } }
}
