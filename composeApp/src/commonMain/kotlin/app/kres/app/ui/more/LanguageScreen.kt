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

/**
 * Dil seçimi. Diller sunucudan gelir (Platform Yönetimi'nden eklenir); seçilen dilin paketi cihazdaysa hemen,
 * değilse sunucudan inince uygulanır. Ekranlar yeni dille yeniden kurulduğu için seçimden sonra ana ekrana dönülür.
 */
@Composable
fun LanguageScreen(container: AppContainer, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val current = container.texts.locale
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
                container.texts.languages().forEach { language ->
                    KRadio(
                        label = language.name,
                        selected = language.code == current,
                        onClick = { if (language.code != current) scope.launch { container.texts.choose(language.code) } },
                    )
                }
            }
        }
    }
}
