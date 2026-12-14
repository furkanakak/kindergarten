package app.kres.app.ui.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut

/**
 * Şeker çip, Material `FilterChip` ile aynı kullanım. Görünüşü [KChip] ile aynıdır (`.chip`): 40 yükseklik,
 * kenarsız açık zemin; seçilince düz marka rengine dolar ve balon gibi şişip yerine oturur.
 */
@Composable
fun FilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val t = LocalSekerBulut.current
    val b = LocalBrand.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pop = remember { Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(selected) {
        if (first) { first = false; return@LaunchedEffect }
        if (selected) pop.animateTo(1f, keyframes { durationMillis = 420; 1.12f at 168 using KresEase; 0.96f at 294 using KresEase; 1f at 420 })
    }
    val press by animateFloatAsState(if (pressed) 0.95f else 1f, tween(300, easing = KresEase))
    val bg by animateColorAsState(if (selected) b.brand else t.surface2, tween(300))
    val fg by animateColorAsState(if (selected) b.onBrand else t.ink, tween(300))
    Box(
        modifier
            .graphicsLayer { val s = pop.value * press; scaleX = s; scaleY = s }
            .alpha(if (enabled) 1f else 0.5f)
            .clip(RoundedCornerShape(percent = 50))
            .background(bg)
            .selectable(selected = selected, enabled = enabled, role = Role.Checkbox, interactionSource = interaction, indication = null, onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides fg) {
            ProvideTextStyle(KresType.chip.copy(color = fg)) { label() }
        }
    }
}

/** Sekmeler, ekranın 18'lik kenar boşluğuyla; görünüşü [KTabs]. */
@Composable
fun PillTabs(titles: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    KTabs(titles, selected, onSelect, modifier.padding(horizontal = KresDims.screen, vertical = 6.dp))
}
