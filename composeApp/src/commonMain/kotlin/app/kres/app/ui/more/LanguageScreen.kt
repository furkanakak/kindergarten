package app.kres.app.ui.more

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
    Page(title = AppText.moreDil(), onBack = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).padding(16.dp)) {
                SectionCard {
                    container.texts.languages().forEach { language ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.RadioButton) {
                                    if (language.code != current) scope.launch { container.texts.choose(language.code) }
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = language.code == current, onClick = null)
                            Text(language.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        }
    }
}
