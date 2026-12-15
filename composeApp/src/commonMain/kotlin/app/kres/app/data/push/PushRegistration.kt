package app.kres.app.data.push

import app.kres.app.session.SessionState
import app.kres.shared.model.RegisterDeviceRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch

/** Cihazın anlık bildirim adresi: Android'de FCM token'ı, iOS'ta FCM'e bağlanmış APNs token'ı. */
data class PushToken(val token: String, val platform: String)

/**
 * Anlık bildirim token'ını veren platform parçası. Firebase projesi açılınca Android'de
 * `FirebaseMessaging.getInstance().token`, iOS'ta `Messaging.messaging().token` ile yazılır ve
 * [app.kres.app.PlatformDependencies.pushTokens] olarak verilir (bkz. docs/canliya-gecis.md).
 * Verilmezse uygulama bildirimsiz çalışır; uygulama içi bildirim kutusu her durumda çalışır.
 */
fun interface PushTokenSource {
    /** Token yoksa (izin verilmedi, servis yok) null. */
    suspend fun token(): PushToken?
}

/** Token'ı sunucuya iletecek uç (`POST /api/me/devices`). */
fun interface DeviceRegistrar {
    suspend fun register(request: RegisterDeviceRequest)
}

/**
 * Her oturum açılışında cihazı sunucuya kaydeder. Anlık bildirim veliye gider (kurum tarafının bildirim alanı yok);
 * tek istisna Platform Yönetimi'nin kurum yöneticisine mesajıdır. Bu yüzden veli bağlamı ya da yönetici bağlamı olmayan
 * (yalnızca öğretmen / personel) hesap cihaz kaydetmez ([app.kres.app.session.Access.receivesPush]). Hem veli hem personel olan hesap
 * kaydeder: cihaz hesabındır, sunucu yalnızca veli üyeliklerinin bildirimini gönderir. Sunucu aynı token'ı tek kayıtta tutar; kayıt başarısız olursa
 * uygulama etkilenmez, bir sonraki açılışta yeniden denenir.
 */
class PushRegistration(
    private val source: PushTokenSource,
    private val registrar: DeviceRegistrar,
) {
    fun start(session: StateFlow<SessionState>, scope: CoroutineScope) {
        scope.launch {
            session.filterIsInstance<SessionState.SignedIn>()
                .distinctUntilChangedBy { it.access.me.user.id }
                .collect { if (it.access.receivesPush) registerOnce() }
        }
    }

    suspend fun registerOnce(): Boolean = try {
        source.token()?.let { registrar.register(RegisterDeviceRequest(it.token, it.platform)); true } ?: false
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }
}
