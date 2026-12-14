package app.kres.app.data.storage

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Görünüm seçimi: sistemin ayarına uy, her zaman açık ya da her zaman koyu. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * Cihaza özel tema seçimi (dil seçimi gibi [CacheStore]'da saklanır; hesaba bağlı değildir). Seçim akış olarak
 * yayınlanır: kök tema bunu dinler, uygulama yeniden başlatılmadan yeni renklere geçer.
 */
class ThemePreference(private val store: CacheStore) {
    private val _mode = MutableStateFlow(read())
    val mode: StateFlow<ThemeMode> = _mode.asStateFlow()

    fun choose(mode: ThemeMode) {
        // Varsayılan (sistem) saklanmaz: kayıt silinir.
        store.write(KEY, mode.name.takeIf { mode != ThemeMode.SYSTEM })
        _mode.value = mode
    }

    private fun read(): ThemeMode = store.read(KEY)?.let { v -> ThemeMode.entries.firstOrNull { it.name == v } } ?: ThemeMode.SYSTEM

    private companion object {
        const val KEY = "theme"
    }
}
