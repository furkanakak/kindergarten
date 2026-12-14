package app.kres.app.navigation

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Ekran dışından gezinme isteği: anlık bildirime dokunma, derin bağlantı (ör. davet linki) ya da ekran görüntüsü
 * turu bir rotayı ([app.kres.app.ui.main] içindeki `*Route` nesneleri) buraya bırakır; oturum açıkken
 * `MainShell` onu açar. Oturum kapalıyken bırakılan istek, oturum açılınca işlenir.
 */
class AppNavigator {
    private val _requests = MutableSharedFlow<Any>(replay = 1, extraBufferCapacity = 8)
    val requests: SharedFlow<Any> = _requests.asSharedFlow()

    fun open(route: Any) {
        _requests.tryEmit(route)
    }

    /** İşlenen isteği unutur; böylece kabuk yeniden çizildiğinde aynı ekran ikinci kez açılmaz. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun handled() = _requests.resetReplayCache()
}
