package app.kres.app

import app.kres.app.data.storage.UserDefaultsCacheStore
import androidx.compose.ui.window.ComposeUIViewController
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.KeychainTokenStore
import io.ktor.client.engine.darwin.Darwin
import platform.UIKit.UIViewController

/** Bağımlılıklar uygulama ömrü boyunca bir kez kurulur. */
private val container: AppContainer by lazy {
    AppContainer(
        config = AppConfig.fromBuild(),
        platform = PlatformDependencies(
            httpEngine = Darwin.create(),
            tokenStore = KeychainTokenStore(),
            cacheStore = UserDefaultsCacheStore(),
        ),
    )
}

/** iOS giriş noktası. Swift tarafı (iosApp/iosApp/ContentView.swift) bu fonksiyonu çağırır. */
fun MainViewController(): UIViewController = ComposeUIViewController { KresApp(container) }
