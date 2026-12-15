package app.kres.app.ui.common

import app.kres.shared.i18n.AppText
import app.kres.app.data.network.ApiException
import app.kres.shared.model.DayLock
import kotlinx.coroutines.CancellationException

/**
 * Sunucudan yüklenen her ekranın üç hâli. ViewModel'ler `StateFlow<LoadState<...>>` yayınlar,
 * ekranlar [LoadStateView] ile bu üç hâli aynı biçimde gösterir.
 */
sealed interface LoadState<out T> {
    data object Loading : LoadState<Nothing>
    data class Failed(val message: String) : LoadState<Nothing>
    data class Ready<T>(val value: T) : LoadState<T>
}

/** Yüklenmiş değer; yükleniyorsa ya da hata varsa null. */
val <T> LoadState<T>.valueOrNull: T? get() = (this as? LoadState.Ready<T>)?.value

/**
 * Hatayı kullanıcıya gösterilecek metne çevirir. Sunucu mesajları Türkçedir; uygulamanın bildiği kodlar (ör. geçmiş
 * gün kilidi) kullanıcının dilinde gösterilir.
 */
fun Throwable.userMessage(): String = when (this) {
    is ApiException -> if (code == DayLock.PAST_DAY_LOCKED) AppText.classroomGecmisGunlerDegistirilemez() else message
    else -> AppText.commonBeklenmeyenBirHataOlustu()
}

/**
 * [block]'u çalıştırır; başarılıysa sonucu, değilse kullanıcıya gösterilecek hatayı döner.
 * Ekrandan çıkıldığında oluşan iptal (CancellationException) yutulmaz, yukarı iletilir.
 */
suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

suspend fun <T> loadState(block: suspend () -> T): LoadState<T> =
    attempt(block).fold(
        onSuccess = { LoadState.Ready(it) },
        onFailure = { LoadState.Failed(it.userMessage()) },
    )
