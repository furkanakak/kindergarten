package app.kres.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf
import app.kres.app.ui.design.KI

/** Ekranın yuvarlak düğmesinin yaptığı iş: ad (erişilebilirlik), ikon ve dokununca olan. */
@Immutable
class PageAction(val label: String, val icon: KI, val onClick: () -> Unit)

/**
 * Bir ekranda hiçbir zaman iki yuvarlak düğme olmaz: kendi ekleme düğmesi olan ekran bunu bildirir, kabuk da
 * alt menünün hızlı işlem düğmesini o ekran açıkken gizler. Geniş ekranda sekme köklerinin düğmesini sol menü
 * taşır: kabuk son bildirilen işi ([current]) menünün düğmesine koyar.
 */
@Stable
class AddActionOwners {
    private val actions = mutableStateListOf<PageAction?>()

    /** Açık ekranlardan en az biri kendi ekleme düğmesini gösteriyor. */
    val claimed: Boolean get() = actions.isNotEmpty()

    /** En son açılan ekranın düğmesi (yoksa ya da ekran yalnız yer tuttuysa null). */
    val current: PageAction? get() = actions.lastOrNull()

    internal fun claim(action: PageAction?) {
        actions.add(action)
    }

    internal fun release(action: PageAction?) {
        val i = actions.lastIndexOf(action)
        if (i >= 0) actions.removeAt(i)
    }
}

/** Kabuğun verdiği kayıt; kabuk dışında (giriş ekranları, önizlemeler) yoktur. */
val LocalAddActionOwners = staticCompositionLocalOf<AddActionOwners?> { null }

/** Geniş ekranda sekme kökü açıkken true: sayfanın düğmesi sayfada değil sol menüde çizilir. */
val LocalFabInRail = compositionLocalOf { false }

/**
 * Ekranın kendi ekleme düğmesi var: bu çağrı ekranda durdukça kabuk hızlı işlem düğmesini göstermez.
 * [PageFab] bunu kendisi çağırır ve [action] ile işini de bildirir (geniş ekranda sol menü onu taşır).
 */
@Composable
fun ClaimAddAction(active: Boolean = true, action: PageAction? = null) {
    val owners = LocalAddActionOwners.current ?: return
    DisposableEffect(owners, active, action) {
        if (active) owners.claim(action)
        onDispose { if (active) owners.release(action) }
    }
}
