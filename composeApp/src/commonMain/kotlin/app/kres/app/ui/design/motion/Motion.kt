package app.kres.app.ui.design.motion

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.PathParser
import app.kres.app.ui.design.KresEase

/*
 * Küçük hareketler (docs/oneriler/v2-animasyon-ve-bilgi-mimarisi.md › a). İlke: hareket bir şeyin olduğunu anlatır
 * (ilerleme, tamamlanma, yeni gelen); süre 300–600 ms, prototipin yaylı eğrisi (`--ease`, [KresEase]). Sistemde
 * "hareketi azalt" açıksa hepsi kapanır: değer anında son hâline geçer.
 */

/** Hareket süreleri (ms). */
object MotionDurations {
    const val Short = 300
    const val Medium = 450
    const val Long = 600

    /** Sırayla belirme aralığı (günlük rapor satırları). */
    const val Stagger = 50
}

/**
 * Hareketi azalt tercihini testte ya da önizlemede zorlamak için. `null` (varsayılan) ise sistem ayarı okunur.
 * Örnek: `CompositionLocalProvider(LocalReduceMotion provides true) { ... }`.
 */
val LocalReduceMotion: ProvidableCompositionLocal<Boolean?> = compositionLocalOf { null }

/** Platformun "hareketi azalt" ayarı: Android animasyon ölçeği 0, iOS Reduce Motion; masaüstünde her zaman `false`. */
@Composable
internal expect fun rememberPlatformReduceMotion(): Boolean

/** Dokunarak çekip yenileme bu platformda var mı (masaüstünde fare/tekerlek: yok). */
internal expect val platformPullToRefresh: Boolean

/** Hareketler kapalı mı: önce [LocalReduceMotion], yoksa sistem ayarı. */
@Composable
fun rememberReduceMotion(): Boolean = LocalReduceMotion.current ?: rememberPlatformReduceMotion()

/** Yaylı eğriyle [durationMillis] süren geçiş; hareket azaltılmışsa anında. */
fun <T> motionSpec(reduce: Boolean, durationMillis: Int = MotionDurations.Medium, delayMillis: Int = 0): AnimationSpec<T> =
    if (reduce) snap() else tween(durationMillis, delayMillis, KresEase)

// Başlıktaki bulutun biçimi (CloudHeader ile aynı çizim; 52×22 kutuda).
private const val CloudData = "M0 22a12 12 0 0 1 9-11.6A16 16 0 0 1 39 7a12 12 0 0 1 13 15z"
internal const val CloudW = 52f
internal const val CloudH = 22f
internal val motionCloudPath: Path by lazy { PathParser().parsePathString(CloudData).toPath() }
