package app.kres.app

import app.kres.app.data.storage.SharedPreferencesCacheStore
import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.KeystoreTokenStore
import io.ktor.client.engine.okhttp.OkHttp

/**
 * Android uygulama nesnesi. Bağımlılıklar burada bir kez kurulur; ekran döndürmede yeniden oluşmaz.
 */
class KresApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(
            config = AppConfig.fromBuild(),
            platform = PlatformDependencies(
                httpEngine = OkHttp.create(),
                tokenStore = KeystoreTokenStore(this),
                cacheStore = SharedPreferencesCacheStore(this),
            ),
        )
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as KresApplication).container
        setContent { KresApp(container) }
    }
}
