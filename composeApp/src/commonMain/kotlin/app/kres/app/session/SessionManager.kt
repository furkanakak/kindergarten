package app.kres.app.session

import app.kres.app.data.network.ApiException
import app.kres.app.data.network.SessionEnd
import app.kres.app.data.repository.AuthRepository
import app.kres.app.data.storage.TokenStore
import app.kres.shared.i18n.AppText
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

        /** Kurum kapatıldıysa (yalnızca yönetici girebilir) silme tarihi; uygulama bilgi ekranı gösterir. */
        val closure get() = access.me.closure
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
    sessionExpired: Flow<SessionEnd>,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<SessionState>(SessionState.Starting)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    /** Seçili çocuk (aynı kurumdaki kardeşler arasında). Bağlam değişince o bağlamın çocuğuna geçer. */
    private var selectedChildId: String? = null

    private val _switching = MutableStateFlow(false)

    /** Başka kuruma geçiş sürüyor (seçici dokunmaları bu sırada yok sayılır). */
    val switching: StateFlow<Boolean> = _switching.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)

    /** Giriş ekranında bir kez gösterilecek açıklama (ör. "Kurumunuzun hesabı askıya alındı"). */
    val notice: StateFlow<String?> = _notice.asStateFlow()

    init {
        scope.launch {
            sessionExpired.collect { end -> if (end.contextClosed) moveToOpenContext(end.notice) else endLocally(end.notice) }
        }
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
            SessionState.SignedIn(Access(auth.me(), selectedChildId))
        } catch (e: ApiException) {
            when {
                // Bağlam kapandı, hesap açık: başka bağlama geçişi oturum sonu akışı yapar (bkz. init).
                e.code == ApiException.CONTEXT_CLOSED -> return
                e.status == 401 -> {
                    tokens.write(null)
                    SessionState.SignedOut
                }
                e.code == ApiException.ORGANIZATION_SUSPENDED -> {
                    tokens.write(null)
                    _notice.value = e.message
                    SessionState.SignedOut
                }
                else -> SessionState.Unreachable(e.message)
            }
        }
    }

    /** Ekranlar `me` bilgisini değiştiren bir işlemden sonra yerel kopyayı güncelleyebilir. */
    fun update(transform: (MeResponse) -> MeResponse) {
        val current = _state.value as? SessionState.SignedIn ?: return
        _state.value = SessionState.SignedIn(Access(transform(current.access.me), selectedChildId))
    }

    /**
     * Seçicide bir çocuğa dokunuldu. Aynı kurumdaysa yalnızca seçili çocuk değişir (token ve kurum aynı kalır);
     * başka kurumdaysa önce o bağlama geçilir: sunucudan yeni token alınır, `me` yeniden okunur; kurum adı ve logosu
     * değişir, renkler (sabit palet) aynı kalır. Çıkış yapılmaz.
     */
    fun selectChild(membershipId: String, childId: String?) {
        val current = _state.value as? SessionState.SignedIn ?: return
        if (membershipId == current.access.me.user.id) {
            selectedChildId = childId
            _state.value = SessionState.SignedIn(Access(current.access.me, childId))
            return
        }
        switchContext(membershipId, childId)
    }

    /** Başka bir bağlama geçer (bkz. [selectChild]); başarısız olursa bulunulan bağlamda kalınır. */
    fun switchContext(membershipId: String, childId: String? = null) {
        if (_switching.value) return
        _switching.value = true
        scope.launch {
            try {
                val response = auth.switchContext(membershipId)
                tokens.write(response.token)
                selectedChildId = childId
                refresh()
            } catch (e: ApiException) {
                if (e.status == 401) endLocally(e.message) else _notice.value = e.message
            } finally {
                _switching.value = false
            }
        }
    }

    /**
     * Bulunulan kurumdaki erişim kapandı (çocuk ayrıldı, veli pasife alındı, kurum askıya alındı) ama hesabın başka
     * açık bağlamı var: çıkış yapılmaz, en son kullanılan açık bağlama geçilir ve kullanıcıya kısa bir not gösterilir.
     */
    private suspend fun moveToOpenContext(notice: String?) {
        if (_switching.value) return
        _switching.value = true
        try {
            val next = auth.contexts().firstOrNull() ?: return endLocally(notice)
            tokens.write(auth.switchContext(next.membershipId).token)
            selectedChildId = null
            _notice.value = notice
            refresh()
        } catch (e: ApiException) {
            // Sunucuya ulaşılamadıysa anahtar silinmez (yeniden denenebilir); oturum gerçekten bittiyse çıkılır.
            if (e.status == 401 || e.status == 403) endLocally(notice) else _state.value = SessionState.Unreachable(e.message)
        } finally {
            _switching.value = false
        }
    }

    /** Girişli hesapla davet kodu: çocuk hesaba eklenir ve onun bağlamına geçilir. Hata ekrana iletilir. */
    suspend fun acceptInvite(code: String, phoneCode: String?) {
        val response = auth.acceptInvite(code, phoneCode)
        tokens.write(response.token)
        selectedChildId = null
        refresh()
        _notice.value = AppText.moreCocukEklendi()
    }

    /**
     * Kullanıcının çıkışı: önce oturum sunucuda kapatılır (token başka yerde kullanılamasın), sonra yerel anahtar silinir.
     * Sunucuya ulaşılamasa da yerelde çıkış yapılır; o token süresi dolunca zaten geçersizdir.
     */
    fun signOut() {
        scope.launch {
            if (tokens.read() != null) runCatching { auth.logout() }
            endLocally(notice = null)
        }
    }

    fun noticeShown() {
        _notice.value = null
    }

    private fun endLocally(notice: String?) {
        tokens.write(null)
        if (notice != null) _notice.value = notice
        _state.value = SessionState.SignedOut
    }
}
