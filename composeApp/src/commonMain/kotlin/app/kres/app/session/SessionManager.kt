package app.kres.app.session

import app.kres.app.data.network.ApiException
import app.kres.app.data.repository.AuthRepository
import app.kres.app.data.storage.TokenStore
import app.kres.shared.model.AuthResponse
import app.kres.shared.model.MeResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Uygulamanın en üst düzey durumu: hangi ekran ağacının gösterileceğini belirler (bkz. App.kt). */
sealed interface SessionState {
    /** Kayıtlı oturum kontrol ediliyor. */
    data object Starting : SessionState

    /** Giriş ekranı. */
    data object SignedOut : SessionState

    /** Kayıtlı oturum var ama sunucuya ulaşılamadı; yeniden denenebilir. */
    data class Unreachable(val message: String) : SessionState

    /**
     * Oturum açık. [access] ekranların görünürlüğünü belirler.
     * `me.consentRequired` true ise önce KVKK onay ekranı gösterilir.
     */
    data class SignedIn(val access: Access) : SessionState {
        val needsConsent: Boolean get() = access.me.consentRequired
    }
}

/**
 * Oturumun tek sahibi: giriş, çıkış, açılışta kayıtlı oturumu geri yükleme ve `GET /api/me` yenileme.
 *
 * [sessionExpired] akışı (ApiClient'tan gelir) herhangi bir istekte 401 alındığında tetiklenir;
 * o zaman anahtar silinir ve kullanıcı giriş ekranına döner.
 */
class SessionManager(
    private val auth: AuthRepository,
    private val tokens: TokenStore,
    sessionExpired: Flow<Unit>,
    scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<SessionState>(SessionState.Starting)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    init {
        scope.launch { sessionExpired.collect { signOut() } }
    }

    /** Uygulama açılışında bir kez çağrılır. */
    suspend fun restore() {
        if (tokens.read() == null) {
            _state.value = SessionState.SignedOut
            return
        }
        _state.value = SessionState.Starting
        refresh()
    }

    /** Giriş ya da davet kodu sonrası alınan anahtarı kaydeder ve kullanıcı bilgisini yükler. */
    suspend fun onAuthenticated(response: AuthResponse) {
        tokens.write(response.token)
        refresh()
    }

    /** `GET /api/me` yeniden okunur: KVKK kararından, modül değişikliğinden sonra çağrılır. */
    suspend fun refresh() {
        _state.value = try {
            SessionState.SignedIn(Access(auth.me()))
        } catch (e: ApiException) {
            when {
                e.status == 401 -> {
                    tokens.write(null)
                    SessionState.SignedOut
                }
                else -> SessionState.Unreachable(e.message)
            }
        }
    }

    /** Ekranlar `me` bilgisini değiştiren bir işlemden sonra yerel kopyayı güncelleyebilir. */
    fun update(transform: (MeResponse) -> MeResponse) {
        val current = _state.value as? SessionState.SignedIn ?: return
        _state.value = SessionState.SignedIn(Access(transform(current.access.me)))
    }

    fun signOut() {
        tokens.write(null)
        _state.value = SessionState.SignedOut
    }
}
