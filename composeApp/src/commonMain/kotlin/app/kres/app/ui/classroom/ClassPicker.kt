package app.kres.app.ui.classroom

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kres.app.session.Access
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KLink
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.Tile
import app.kres.shared.i18n.AppText
import app.kres.shared.model.GroupDto

/**
 * Personelin seçili sınıfı: Bugün, Yoklama ve konu sayfaları aynı seçimi paylaşır (bir sayfada sınıf değişince
 * öbürleri de o sınıfla açılır). [groupId] null ise "Tüm sınıflar" (yalnız müdürün Bugün sayfasında).
 */
@Stable
class ClassChoice(initial: String?) {
    var groupId by mutableStateOf(initial)
}

/** Yoklamada "Tüm öğrenciler" seçimi (yetkili olunan bütün sınıflar); diğer sayfalarda ilk sınıf sayılır. */
const val ALL_CHILDREN = "*all-children*"

/** Kabuğun verdiği ortak seçim; kabuk dışında (önizleme, test) yoktur ve sayfa kendi seçimini tutar. */
val LocalClassChoice = staticCompositionLocalOf<ClassChoice?> { null }

/**
 * Sayfanın sınıfı: ortak seçimden; seçim yoksa ya da bu sayfa "Tüm sınıflar"ı göstermiyorsa ilk sınıf.
 * Dönen ikinci değer seçimi değiştirir.
 */
@Composable
fun rememberClassSelection(access: Access, allowAll: Boolean, allChildrenOption: Boolean = false): Pair<String?, (String?) -> Unit> {
    val shared = LocalClassChoice.current
    val local = remember { ClassChoice(null) }
    val choice = shared ?: local
    val groups = access.pickerGroups
    // Yoklamanın "Tüm öğrenciler" seçimi ayrı bir değerle tutulur: varsayılan (seçim yok) yine ilk sınıftır.
    if (allChildrenOption && choice.groupId == ALL_CHILDREN) return ALL_CHILDREN to { id: String? -> choice.groupId = id }
    val current = choice.groupId?.takeIf { id -> groups.any { it.id == id } }
    val effective = when {
        current != null -> current
        allowAll && access.canSeeAllClasses -> null
        else -> groups.firstOrNull()?.id
    }
    return effective to { id: String? -> choice.groupId = id }
}

/**
 * Sınıf seçici satırı ("Papatya Sınıfı · 8 çocuk · Değiştir"). Dokununca alttan aramalı ve kayan liste açılır;
 * 8–10 sınıflı kurumlara göre. Müdür listede önce "Tüm sınıflar"ı görür ([allowAll]); öğretmen yalnız kendi sınıflarını.
 * [allLabel] verilirse (yoklamada "Tüm öğrenciler") bu seçenek her personele, kendi sınıflarının hepsi için çıkar.
 */
@Composable
fun ClassPickerRow(
    access: Access,
    selectedId: String?,
    allowAll: Boolean,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
    allLabel: String? = null,
) {
    val groups = access.pickerGroups
    val showAll = allowAll && (allLabel != null || access.canSeeAllClasses)
    val allTitle = allLabel ?: AppText.v2homeTumSiniflar()
    var open by remember { mutableStateOf(false) }
    val selected = groups.firstOrNull { it.id == selectedId }
    val canChange = groups.size > 1 || showAll
    Tile(
        title = selected?.name ?: allTitle,
        modifier = modifier,
        icon = KI.Users,
        subtitle = if (selected != null) groupLine(selected) else AppText.akisCocukSayisi(groups.sumOf { it.participantCount }),
        showChevron = false,
        end = if (canChange) ({ KLink(AppText.akisDegistir(), { open = true }) }) else null,
        onClick = if (canChange) ({ open = true }) else null,
    )
    ClassPickerSheet(groups, selectedId, showAll, visible = open, allTitle = allTitle, onDismiss = { open = false }, onSelect = {
        onSelect(if (it == null && allLabel != null) ALL_CHILDREN else it)
        open = false
    })
}

/** Aramalı sınıf listesi (alt sayfa, kayan). */
@Composable
internal fun ClassPickerSheet(
    groups: List<GroupDto>,
    selectedId: String?,
    showAll: Boolean,
    visible: Boolean,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit,
    allTitle: String = AppText.v2homeTumSiniflar(),
) {
    var query by remember(visible) { mutableStateOf("") }
    KSheet(visible = visible, onDismiss = onDismiss, title = AppText.akisSinifSec()) {
        KField(query, { query = it }, label = AppText.v2homeSinifAra(), icon = KI.Search)
        val shown = filterGroups(groups, query)
        if (showAll && query.isBlank()) {
            Tile(
                title = allTitle,
                icon = KI.Users,
                subtitle = AppText.akisCocukSayisi(groups.sumOf { it.participantCount }),
                showChevron = false,
                end = if (selectedId == null) ({ KIcon(KI.Check, size = 22.dp) }) else null,
                onClick = { onSelect(null) },
            )
        }
        if (shown.isEmpty()) Note(AppText.v2homeSinifBulunamadi())
        shown.forEach { g ->
            Tile(
                title = g.name,
                icon = KI.Users,
                subtitle = groupLine(g),
                showChevron = false,
                end = if (g.id == selectedId) ({ KIcon(KI.Check, size = 22.dp) }) else null,
                onClick = { onSelect(g.id) },
            )
        }
    }
}

private fun groupLine(g: GroupDto): String =
    listOfNotNull(
        AppText.akisCocukSayisi(g.participantCount),
        g.teacherNames.takeIf { it.isNotEmpty() }?.joinToString(", "),
    ).joinToString(" · ")
