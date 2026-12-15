package app.kres.app.ui.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal actual fun SheetWindow(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Popup(onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        // iOS'ta kenardan kaydırarak geri gitme alt sayfayı / pencereyi kapatır (alttaki sayfayı değil).
        BackHandler(onBack = onDismiss)
        content()
    }
}
