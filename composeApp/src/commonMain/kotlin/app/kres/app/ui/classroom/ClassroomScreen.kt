package app.kres.app.ui.classroom

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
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
import app.kres.app.session.ClassroomSection
import app.kres.app.ui.common.ChoiceRow
import app.kres.app.ui.common.DateSwitcher
import app.kres.app.ui.common.Page
import kotlinx.datetime.LocalDate

/**
 * Personelin sınıf ekranı. Üstte sınıf ve gün seçilir, altta bölümler (yoklama, yemek, ilaç, teslim) sekme olarak durur.
 * Hangi bölümlerin görüneceğini [Access.classroomSections] belirler: örneğin servis görevlisi yalnızca
 * yoklamayı (salt okunur) ve teslim zincirini görür.
 *
 * Her bölüm kendi ViewModel'ini sınıf + gün anahtarıyla kurar; sınıf ya da gün değişince bölüm yeniden yüklenir.
 */
@OptIn(ExperimentalMaterial3Api::class) // SecondaryTabRow
@Composable
fun ClassroomScreen(container: AppContainer, access: Access) {
    val today = remember { access.today() }
    val sections = access.classroomSections
    var groupId by rememberSaveable { mutableStateOf(access.groups.first().id) }
    var dateText by rememberSaveable { mutableStateOf(today.toString()) } // LocalDate kaydedilemediği için metin
    var sectionIndex by rememberSaveable { mutableStateOf(0) }
    val date = LocalDate.parse(dateText)
    val section = sections[sectionIndex.coerceIn(sections.indices)]
    val group = access.groups.first { it.id == groupId }

    var message by remember { mutableStateOf<String?>(null) }
    val showMessage: (String) -> Unit = { message = it }

    Page(title = group.name, message = message, onMessageShown = { message = null }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
            if (access.groups.size > 1) {
                ChoiceRow(access.groups, group, label = { it.name }, onSelect = { groupId = it.id })
            }
            DateSwitcher(date, today, onChange = { dateText = it.toString() }, modifier = Modifier.widthIn(max = 720.dp))
            if (sections.size > 1) {
                SecondaryTabRow(selectedTabIndex = sections.indexOf(section), modifier = Modifier.widthIn(max = 720.dp)) {
                    sections.forEachIndexed { index, s ->
                        Tab(selected = s == section, onClick = { sectionIndex = index }, text = { Text(s.title) })
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Column(Modifier.weight(1f).widthIn(max = 720.dp)) {
                val key = "$groupId/$date"
                when (section) {
                    ClassroomSection.ATTENDANCE -> AttendanceSection(container, access, groupId, date, key, showMessage)
                    ClassroomSection.MEALS -> MealsSection(container, groupId, date, key, showMessage)
                    ClassroomSection.MEDICATION -> DosesSection(container, access, groupId, date, key, showMessage)
                    ClassroomSection.HANDOVER -> HandoverSection(container, access, groupId, date, isToday = date == today, key, showMessage)
                }
            }
        }
    }
}

/** Bölümlerin altındaki açıklama satırı. */
@Composable
internal fun SectionHint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}
