package app.kres.app.ui.classroom

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.kres.app.ui.design.KChip
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.Tile
import app.kres.shared.i18n.AppText
import app.kres.shared.model.GroupDto

/** Bu sayıdan çok sınıf varsa şeridin sonunda aramalı seçiciyi açan "Tüm sınıflar" çipi durur. */
internal const val GROUP_SEARCH_THRESHOLD = 5

/** Aramada eşleşen sınıflar: ad büyük / küçük harfe bakmadan aranır; boş arama hepsini verir. */
internal fun filterGroups(groups: List<GroupDto>, query: String): List<GroupDto> {
    val q = query.trim()
    return if (q.isEmpty()) groups else groups.filter { it.name.contains(q, ignoreCase = true) }
}

/**
 * Personelin sınıf seçicisi: tek satırda yana kayan çipler (alt satıra kaymaz); seçili çip görünür alana getirilir.
 * 8–10 sınıflı kurumlar için [GROUP_SEARCH_THRESHOLD]'dan çok sınıf varsa sonda "Tüm sınıflar" çipi alttan aramalı
 * bir liste açar.
 */
@Composable
internal fun GroupPicker(groups: List<GroupDto>, selectedId: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    var searching by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    LaunchedEffect(selectedId) {
        val index = groups.indexOfFirst { it.id == selectedId }
        if (index >= 0) listState.animateScrollToItem(index)
    }
    LazyRow(
        modifier.fillMaxWidth(),
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 2.dp),
    ) {
        items(groups, key = { it.id }) { g ->
            KChip(g.name, selected = g.id == selectedId, onClick = { onSelect(g.id) }, role = Role.RadioButton)
        }
        if (groups.size > GROUP_SEARCH_THRESHOLD) {
            item(key = "all") {
                KChip(AppText.v2homeTumSiniflar(), selected = false, onClick = { searching = true }, icon = KI.Search, role = Role.Button)
            }
        }
    }

    var query by remember(searching) { mutableStateOf("") }
    KSheet(visible = searching, onDismiss = { searching = false }, title = AppText.v2homeTumSiniflar()) {
        KField(query, { query = it }, label = AppText.v2homeSinifAra())
        val shown = filterGroups(groups, query)
        if (shown.isEmpty()) Note(AppText.v2homeSinifBulunamadi())
        shown.forEach { g ->
            Tile(
                title = g.name,
                icon = KI.Users,
                subtitle = listOfNotNull(g.ageRange, g.teacherNames.takeIf { it.isNotEmpty() }?.joinToString(", ")).joinToString(" · ").ifBlank { null },
                showChevron = false,
                end = if (g.id == selectedId) ({ KIcon(KI.Check, size = 22.dp) }) else null,
                onClick = {
                    onSelect(g.id)
                    searching = false
                },
            )
        }
    }
}
