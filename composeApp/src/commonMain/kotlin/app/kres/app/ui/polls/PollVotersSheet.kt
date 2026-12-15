package app.kres.app.ui.polls

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import app.kres.app.session.Access
import app.kres.app.ui.common.Avatar
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.Loader
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.Tile
import app.kres.shared.i18n.AppText
import app.kres.shared.model.PollDto
import app.kres.shared.model.PollOptionDto
import app.kres.shared.model.PollVoterDto
import app.kres.shared.model.PollVotersDto

/** Anket ekranının test etiketleri. */
object PollTags {
    const val ANONYMOUS = "poll-anonymous"
    const val ANONYMOUS_NOTE = "poll-anonymous-note"
    const val ANONYMOUS_CHECK = "poll-anonymous-check"
    const val VOTERS = "poll-voters"
    fun option(id: String) = "poll-option-$id"
}

/** Bu sayıdan çok veli varsa listenin üstünde arama alanı çıkar. */
internal const val VOTER_SEARCH_THRESHOLD = 8

/** Aramada eşleşen veliler: veli ya da çocuk adı, büyük / küçük harfe bakmadan. Boş arama hepsini verir. */
internal fun filterVoters(voters: List<PollVoterDto>, query: String): List<PollVoterDto> {
    val q = query.trim()
    if (q.isEmpty()) return voters
    return voters.filter { v -> v.name.contains(q, ignoreCase = true) || v.children.any { it.name.contains(q, ignoreCase = true) } }
}

/**
 * Personel: bir seçeneğe oy veren veliler ve çocukları (alt sayfa). Başlık seçenek metni ve oy sayısıdır; liste uzunsa
 * aranabilir. Anonim ankette bu sayfa hiç açılmaz (sunucu da adları vermez).
 */
@Composable
internal fun PollVotersSheet(
    poll: PollDto,
    option: PollOptionDto,
    result: LoadState<PollVotersDto>,
    access: Access,
    visible: Boolean,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
) {
    var query by remember(poll.id, option.id, visible) { mutableStateOf("") }
    KSheet(visible = visible, onDismiss = onDismiss, title = AppText.pollsSecenekOySayisi(option.text, option.votes)) {
        Note(poll.question)
        when (result) {
            LoadState.Loading -> Loader(AppText.feedYukleniyor())
            is LoadState.Failed -> {
                Note(result.message)
                KButton(AppText.commonTekrarDene(), onClick = onRetry, kind = ButtonKind.Secondary, fill = true)
            }
            is LoadState.Ready -> {
                val entry = result.value.options.firstOrNull { it.optionId == option.id }
                val voters = entry?.voters.orEmpty()
                val hidden = entry?.hiddenVoters ?: 0
                if (voters.size > VOTER_SEARCH_THRESHOLD) {
                    KField(query, { query = it }, label = AppText.pollsVeliYaDaCocukAra(), icon = KI.Search)
                }
                val shown = filterVoters(voters, query)
                when {
                    voters.isEmpty() && hidden == 0 -> Note(AppText.pollsBuSecenegeOyYok(), Modifier.fillMaxWidth(), center = true)
                    shown.isEmpty() && voters.isNotEmpty() -> Note(AppText.pollsEslesenVeliYok(), Modifier.fillMaxWidth(), center = true)
                }
                shown.forEach { voter ->
                    Tile(
                        title = voter.name,
                        modifier = Modifier.testTag(PollTags.VOTERS).semantics(mergeDescendants = true) {},
                        subtitle = voterLine(voter, access),
                        leading = { Avatar(voter.name, null) },
                        showChevron = false,
                    )
                }
                if (hidden > 0) Note(AppText.pollsKapsamDisiVeli(hidden))
            }
        }
        KButton(AppText.designTamam(), onClick = onDismiss, kind = ButtonKind.Text, fill = true)
    }
}

/** "Defne Çelik (Papatyalar, Anne) · Oy: 14 Aralık 10:30" */
private fun voterLine(voter: PollVoterDto, access: Access): String =
    listOfNotNull(
        voter.children.joinToString(", ") { child ->
            val detail = listOfNotNull(child.groupName, child.relation).joinToString(", ")
            if (detail.isEmpty()) child.name else "${child.name} ($detail)"
        }.ifEmpty { null },
        AppText.pollsOyTarihi(Format.dateTime(voter.votedAt, access.timeZone)),
    ).joinToString(" · ")
