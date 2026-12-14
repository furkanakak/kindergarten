package app.kres.app.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.mix

/**
 * Birincil şeker düğme, Material `Button` ile aynı kullanım (onClick, modifier, enabled, içerik). Görünüşü [KButton]
 * ile aynıdır (`.btn.p`): 50 yükseklik, hap biçimi, altında %70 marka + siyah 6'lık kalınlık; basınca iner ve ezilir.
 */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 22.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val b = LocalBrand.current
    val ledge = mix(b.brand, 0.70f, Color.Black)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed && enabled) 1f else 0f, tween(350, easing = KresEase))
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier
            .padding(bottom = 6.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .graphicsLayer {
                translationY = press * 5.dp.toPx()
                scaleX = 1f + press * 0.03f
                scaleY = 1f - press * 0.06f
            }
            .drawBehind {
                val d = 6.dp.toPx() * (1 - press) + 1.dp.toPx() * press
                drawRoundRect(ledge.copy(alpha = 1 - press), topLeft = Offset(0f, d), size = size, cornerRadius = CornerRadius(size.height / 2))
            }
            .clip(shape)
            .background(b.brand)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 50.dp)
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides b.onBrand) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(color = b.onBrand)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
            }
        }
    }
}
