package app.kres.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Bir ekranda hiçbir zaman iki yuvarlak "+" düğmesi olmaz: kendi ekleme düğmesi olan ekran bunu bildirir, kabuk da
 * alt menünün hızlı işlem düğmesini (FAB) o ekran açıkken gizler. Ekranın kendi düğmesi FAB'ın yerine geçer.
 */
@Stable
class AddActionOwners {
    private var count by mutableIntStateOf(0)

    /** Açık ekranlardan en az biri kendi ekleme düğmesini gösteriyor. */
    val claimed: Boolean get() = count > 0

    internal fun claim() {
        count++
    }

    internal fun release() {
        count = (count - 1).coerceAtLeast(0)
    }
}

/** Kabuğun verdiği kayıt; kabuk dışında (giriş ekranları, önizlemeler) yoktur. */
val LocalAddActionOwners = staticCompositionLocalOf<AddActionOwners?> { null }

/**
 * Ekranın kendi ekleme düğmesi var: bu çağrı ekranda durdukça kabuk hızlı işlem düğmesini göstermez.
 * [PageFab] bunu kendisi çağırır; başlık çubuğunda "+" gösteren ekranlar (ör. etkinlikler) elle çağırır.
 */
@Composable
fun ClaimAddAction(active: Boolean = true) {
    val owners = LocalAddActionOwners.current ?: return
    DisposableEffect(owners, active) {
        if (active) owners.claim()
        onDispose { if (active) owners.release() }
    }
}
