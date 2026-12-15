package app.kres.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIPasteboard

/** iPhone'da tel: bağlantısı arama ekranını açar; açılamazsa (iPad, simülatör) numara panoya kopyalanır. */
@Composable
actual fun rememberPlatformPhoneDialer(): PhoneDialer = remember {
    PhoneDialer { number, onCopied ->
        val copy = {
            UIPasteboard.generalPasteboard.string = number
            onCopied()
        }
        val url = NSURL.URLWithString("tel:$number")
        if (url == null) {
            copy()
        } else {
            UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any?>(), completionHandler = { opened ->
                if (!opened) copy()
            })
        }
    }
}
