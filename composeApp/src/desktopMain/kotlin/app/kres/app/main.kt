package app.kres.app

import app.kres.app.data.storage.PreferencesCacheStore
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.PreferencesTokenStore
import io.ktor.client.engine.java.Java

/** Masaüstü (Windows, macOS, Linux) giriş noktası: `.\gradlew.bat :composeApp:run` */
fun main() {
    val config = AppConfig.fromBuild()
    val container = AppContainer(
        config = config,
        platform = PlatformDependencies(
            httpEngine = Java.create(),
            tokenStore = PreferencesTokenStore(),
            cacheStore = PreferencesCacheStore(),
        ),
    )
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = config.appDisplayName,
            state = rememberWindowState(width = 1100.dp, height = 760.dp),
        ) {
            KresApp(container)
        }
    }
}
