package app.kres.app.ui.design

import android.graphics.BlurMaskFilter
import androidx.compose.ui.graphics.Paint

internal actual fun Paint.applyBlur(sigmaPx: Float) {
    // Android yarıçap ister: sigma = 0.57735 * yarıçap + 0.5.
    val radius = ((sigmaPx - 0.5f) / 0.57735f).coerceAtLeast(0.5f)
    asFrameworkPaint().maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
}
