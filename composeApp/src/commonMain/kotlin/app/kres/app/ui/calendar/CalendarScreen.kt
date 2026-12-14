package app.kres.app.ui.calendar

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kres.app.AppContainer
import app.kres.app.session.Access
import app.kres.app.ui.common.BarAction
import app.kres.app.ui.common.Page
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KTabs
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.moduleColor

private enum class CalendarPart(val title: String) { EVENTS(AppText.calendarEtkinlikler()), MENU(AppText.calendarYemekListesi()) }

/** Başlık çubuğundaki bir düğme (`.tb-b`). */
internal class BarSpec(val icon: KI, val label: String, val onClick: () -> Unit)

/** Bölümün sayfa başlığına verdiği parçalar: başlık üstündeki küçük satır (gösterilen ay) ve çubuk düğmesi. */
@Stable
internal class CalendarChrome {
    var subtitle by mutableStateOf<String?>(null)
    var action by mutableStateOf<BarSpec?>(null)
}

/** Bölüm listelerinin iç boşluğu: başlığın altından başlar, alt menünün arkasında kalmaz. */
internal fun calendarListPadding(padding: PaddingValues) = PaddingValues(
    start = KresDims.screen,
    end = KresDims.screen,
    top = padding.calculateTopPadding() + KresDims.screen,
    bottom = padding.calculateBottomPadding() + 40.dp,
)

/**
 * "Takvim" sekmesi: etkinlik takvimi (Şeker Bulut `event`, izin formlarıyla) ve aylık yemek listesi (`meals`).
 * Başlık rengi bölümün modül rengidir; başlığın üstünde gösterilen ay yazar.
 */
@Composable
fun CalendarScreen(container: AppContainer, access: Access) {
    val parts = buildList {
        if (access.showEvents) add(CalendarPart.EVENTS)
        if (access.showMenu) add(CalendarPart.MENU)
    }
    var selected by rememberSaveable { mutableStateOf(0) }
    val part = parts[selected.coerceIn(parts.indices)]
    var message by remember { mutableStateOf<String?>(null) }
    val chrome = remember { CalendarChrome() }

    Page(
        title = AppText.calendarTakvim(),
        subtitle = chrome.subtitle,
        headerColor = moduleColor(if (part == CalendarPart.MENU) KI.Meal else KI.Cal),
        message = message,
        onMessageShown = { message = null },
        header = if (parts.size > 1) {
            { KTabs(parts.map { it.title }, parts.indexOf(part), onSelect = { selected = it }) }
        } else {
            null
        },
        actions = { chrome.action?.let { BarAction(it.icon, it.label, it.onClick) } },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                when (part) {
                    CalendarPart.EVENTS -> EventsPart(container, access, padding, chrome, showMessage = { message = it })
                    CalendarPart.MENU -> MenuPart(container, access, padding, chrome, showMessage = { message = it })
                }
            }
        }
    }
}
