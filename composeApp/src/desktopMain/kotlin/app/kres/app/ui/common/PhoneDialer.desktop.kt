package app.kres.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.net.URI

/** Bilgisayarda tel: bağlantısı sistemdeki arama uygulamasına gider; yoksa numara panoya kopyalanır. */
@Composable
actual fun rememberPlatformPhoneDialer(): PhoneDialer = remember {
    PhoneDialer { number, onCopied ->
        val opened = runCatching {
            val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
            if (desktop != null && desktop.isSupported(Desktop.Action.BROWSE)) {
                desktop.browse(URI("tel", number, null))
                true
            } else false
        }.getOrDefault(false)
        if (!opened) {
            runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(number), null) }
            onCopied()
        }
    }
}
