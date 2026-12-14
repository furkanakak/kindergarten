package app.kres.app.ui.more

import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KRadio
import app.kres.app.ui.design.moduleColor
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.kres.app.AppContainer
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.SectionCard
import app.kres.shared.i18n.AppText
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.sp
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.Note
import app.kres.shared.model.languageFlag

/**
 * Dil seçimi. Diller sunucudan gelir (Platform Yönetimi'nden eklenir); seçilen dilin paketi cihazdaysa hemen,
 * değilse sunucudan inince uygulanır. Ekranlar yeni dille yeniden kurulduğu için seçimden sonra ana ekrana dönülür.
 */
@Composable
fun LanguageScreen(container: AppContainer, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val current = container.texts.locale
    var query by remember { mutableStateOf("") }
    Page(title = AppText.moreDil(), onBack = onBack, headerColor = moduleColor(KI.Gear)) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val languages = container.texts.languages()
                // Dil adıyla ya da koduyla arama (diller Platform Yönetimi'nden eklenir).
                KField(query, { query = it }, label = AppText.v2peopleDilAra(), icon = KI.Search)
                val q = query.trim().lowercase()
                val shown = languages.filter { q.isEmpty() || it.name.lowercase().contains(q) || it.code.lowercase().startsWith(q) }
                if (shown.isEmpty()) Note(AppText.v2peopleSonucYok())
                shown.forEach { language ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        KRadio(
                            label = language.name,
                            selected = language.code == current,
                            onClick = { if (language.code != current) scope.launch { container.texts.choose(language.code) } },
                            modifier = Modifier.weight(1f),
                        )
                        // Bayrak dilin kendisinden (bölge yazılıysa o ülke); bilinmeyen dilde boş kalır.
                        Text(languageFlag(language.code), fontSize = 24.sp, modifier = Modifier.clearAndSetSemantics {})
                    }
                }
            }
        }
    }
}
