package app.kres.app.uitest

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import app.kres.app.ui.theme.KresTheme

/**
 * Arayüz testlerinde ekranın çizildiği kap: uygulama teması, yaşam döngüsü ve ViewModel deposu.
 * Ekranlar `viewModel { ... }` ve `collectAsStateWithLifecycle()` kullandığı için ikisi de gerekir.
 */
@Composable
fun TestHost(dark: Boolean? = null, content: @Composable () -> Unit) {
    val owner = remember {
        object : LifecycleOwner, ViewModelStoreOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
            override val viewModelStore = ViewModelStore()
        }
    }
    CompositionLocalProvider(LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
        if (dark == null) KresTheme(content = content) else KresTheme(dark = dark, content = content)
    }
}
