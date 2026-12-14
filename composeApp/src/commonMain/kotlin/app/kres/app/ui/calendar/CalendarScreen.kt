package app.kres.app.ui.calendar

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import app.kres.app.ui.common.Page

private enum class CalendarPart(val title: String) { EVENTS(AppText.calendarEtkinlikler()), MENU(AppText.calendarYemekListesi()) }

/** "Takvim" sekmesi: etkinlik takvimi (izin formlarıyla) ve aylık yemek listesi. */
@OptIn(ExperimentalMaterial3Api::class) // SecondaryTabRow
@Composable
fun CalendarScreen(container: AppContainer, access: Access) {
    val parts = buildList {
        if (access.showEvents) add(CalendarPart.EVENTS)
        if (access.showMenu) add(CalendarPart.MENU)
    }
    var selected by rememberSaveable { mutableStateOf(0) }
    val part = parts[selected.coerceIn(parts.indices)]
    var message by remember { mutableStateOf<String?>(null) }

    Page(title = AppText.calendarTakvim(), message = message, onMessageShown = { message = null }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
            if (parts.size > 1) {
                SecondaryTabRow(selectedTabIndex = parts.indexOf(part), modifier = Modifier.widthIn(max = 720.dp)) {
                    parts.forEachIndexed { index, p ->
                        Tab(selected = p == part, onClick = { selected = index }, text = { Text(p.title) })
                    }
                }
            }
            Column(Modifier.weight(1f).widthIn(max = 720.dp)) {
                when (part) {
                    CalendarPart.EVENTS -> EventsPart(container, access, showMessage = { message = it })
                    CalendarPart.MENU -> MenuPart(container, access, showMessage = { message = it })
                }
            }
        }
    }
}
