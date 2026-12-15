package app.kres.app.ui.lessonplan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kres.app.AppContainer
import app.kres.app.session.Access
import app.kres.app.ui.common.attempt
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.Section
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.LessonPlanText
import app.kres.shared.model.LessonEntryDto
import app.kres.shared.model.LessonPlanStatus

/** Ana sayfa kartında en çok gösterilen ders. */
private const val HOME_ROWS = 3

/**
 * Velinin ana sayfasındaki "Bugünün programı": seçili çocuğun sınıfının yayındaki haftasından bugünün dersleri.
 * Modül kapalıysa, hafta yayında değilse ya da bugün ders yoksa boş liste (kart hiç gösterilmez). Hata da sessizce
 * boş sayılır: kart ana sayfanın yan bilgisidir, ana sayfayı hataya düşürmez. [refresh] true olunca yeniden yüklenir.
 */
@Composable
fun rememberLessonPlanToday(container: AppContainer, access: Access, groupId: String?, refresh: Boolean = false): List<LessonEntryDto> {
    var entries by remember(groupId) { mutableStateOf(emptyList<LessonEntryDto>()) }
    val enabled = access.isGuardian && access.showLessonPlan && groupId != null
    LaunchedEffect(groupId, enabled, refresh) {
        if (!enabled || refresh) return@LaunchedEffect
        val today = access.today()
        attempt { container.lessonPlanRepository.week(groupId!!, today) }.onSuccess { week ->
            entries = if (week.status == LessonPlanStatus.PUBLISHED) week.entries.filter { it.day == today } else emptyList()
        }
    }
    return if (enabled) entries else emptyList()
}

/** Ana sayfa listesine "Bugünün programı" bölümünü ekler (ders yoksa hiçbir şey). */
fun LazyListScope.lessonPlanTodayItem(entries: List<LessonEntryDto>, onNavigate: (Any) -> Unit) {
    if (entries.isEmpty()) return
    item(key = "lesson-plan-today") {
        Section(LessonPlanText.bugununProgrami()) {
            Card(onClick = { onNavigate(LessonPlanRoute()) }, spacing = 10.dp) {
                entries.take(HOME_ROWS).forEach { e -> CompactRow(e) }
                val more = entries.size - HOME_ROWS
                Text(
                    if (more > 0) LessonPlanText.dahaFazla(more.toString()) else LessonPlanText.programiAc(),
                    style = KresType.link,
                    color = LocalSekerBulut.current.muted,
                )
            }
        }
    }
}

@Composable
private fun CompactRow(entry: LessonEntryDto) {
    val t = LocalSekerBulut.current
    Row(
        Modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LessonAreaBadge(entry.area, box = 36.dp, icon = 22.dp)
        Column {
            Text(entry.title, style = MaterialTheme.typography.titleSmall, color = t.ink, maxLines = 1)
            Text("${entry.timeText()} · ${entry.area.label}", style = KresType.tileSub, color = t.muted)
        }
    }
}
