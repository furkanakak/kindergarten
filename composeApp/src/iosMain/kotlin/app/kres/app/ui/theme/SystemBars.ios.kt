package app.kres.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import platform.UIKit.UIApplication
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIWindow

/**
 * iOS: pencerenin arayüz stili uygulamanın temasına zorlanır; varsayılan durum çubuğu stili buna göre açık ya da
 * koyu simgeye geçer (Info.plist'e ek ayar gerekmez).
 */
@Composable
internal actual fun SystemBarAppearance(dark: Boolean) {
    LaunchedEffect(dark) {
        // İlk karede pencere henüz bağlanmamış olabilir: bir kare beklenir.
        withFrameNanos { }
        val style = if (dark) UIUserInterfaceStyle.UIUserInterfaceStyleDark else UIUserInterfaceStyle.UIUserInterfaceStyleLight
        UIApplication.sharedApplication.windows.forEach { (it as? UIWindow)?.overrideUserInterfaceStyle = style }
    }
}
