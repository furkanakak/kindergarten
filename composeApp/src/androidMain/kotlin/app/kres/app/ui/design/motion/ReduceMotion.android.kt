package app.kres.app.ui.design.motion

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** Android'de "Animasyonları kaldır" (erişilebilirlik) animasyon ölçeğini 0 yapar; o zaman hareketler kapanır. */
@Composable
internal actual fun rememberPlatformReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val scale = runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        scale == 0f
    }
}

internal actual val platformPullToRefresh: Boolean = true
