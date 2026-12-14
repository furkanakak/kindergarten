package app.kres.app.ui.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.compositeOver
import app.kres.app.ui.theme.darken

/** Seçili öğenin dolgusu: markanın açık tonundan kendisine yukarıdan aşağı geçiş. */
@Composable
internal fun candyFill(brand: Color) = Brush.verticalGradient(listOf(brand.copy(alpha = 0.78f).compositeOver(Color.White), brand))

/**
 * Şeker çip: seçilince marka renginde dolar, alttan gölgeli olur ve yaylanarak hafifçe yükselir; seçili değilken
 * çerçevesiz, açık zeminli. Material `FilterChip` ile aynı kullanım (selected, onClick, label).
 */
@Composable
fun FilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val brand = MaterialTheme.colorScheme.primary
    val tokens = LocalSekerBulut.current
    val lift by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
    val content by animateColorAsState(if (selected) MaterialTheme.colorScheme.onPrimary else tokens.ink)
    val fill = candyFill(brand)
    val ledge = brand.darken(0.38f)
    val idle = brand.copy(alpha = 0.06f).compositeOver(tokens.surface2)
    Box(
        modifier
            .padding(bottom = 4.dp)
            .graphicsLayer { translationY = -2.dp.toPx() * lift }
            .alpha(if (enabled) 1f else 0.5f)
            .drawBehind {
                val r = CornerRadius(size.height / 2)
                if (lift > 0.01f) drawRoundRect(ledge.copy(alpha = lift), topLeft = Offset(0f, 4.dp.toPx() * lift), size = size, cornerRadius = r)
                drawRoundRect(idle, size = size, cornerRadius = r)
                if (lift > 0.01f) drawRoundRect(fill, size = size, cornerRadius = r, alpha = lift)
            }
            .clip(RoundedCornerShape(percent = 50))
            .selectable(selected = selected, enabled = enabled, role = Role.Checkbox, onClick = onClick)
            .height(36.dp)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides content) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge) { label() }
        }
    }
}

/**
 * Şeker sekmeler: açık zeminli hap içinde, seçili sekmenin arkasında marka renginde şeker bir hap yaylanarak kayar.
 * `SecondaryTabRow` yerine; sekme sayısı az olan bölümler (Yoklama / Yemek / İlaç / Teslim) için.
 */
@Composable
fun PillTabs(titles: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val brand = MaterialTheme.colorScheme.primary
    val tokens = LocalSekerBulut.current
    val track = brand.copy(alpha = 0.06f).compositeOver(tokens.surface2)
    val fill = candyFill(brand)
    val ledge = brand.darken(0.38f)
    BoxWithConstraints(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(46.dp)
            .background(track, RoundedCornerShape(percent = 50)).padding(4.dp),
    ) {
        val slot = maxWidth / titles.size.coerceAtLeast(1)
        val x by animateDpAsState(slot * selected, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow))
        Box(
            Modifier.offset(x = x).width(slot).fillMaxHeight().padding(bottom = 3.dp).drawBehind {
                val r = CornerRadius(size.height / 2)
                drawRoundRect(ledge, topLeft = Offset(0f, 3.dp.toPx()), size = size, cornerRadius = r)
                drawRoundRect(fill, size = size, cornerRadius = r)
            },
        )
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            titles.forEachIndexed { index, title ->
                val on = index == selected
                val color by animateColorAsState(if (on) MaterialTheme.colorScheme.onPrimary else tokens.muted)
                Box(
                    Modifier.weight(1f).fillMaxHeight().padding(bottom = 3.dp)
                        .selectable(on, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onSelect(index) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(title, color = color, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
