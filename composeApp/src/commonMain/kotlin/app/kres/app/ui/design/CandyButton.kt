package app.kres.app.ui.design

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.kres.app.ui.theme.darken
import androidx.compose.material3.Button as MaterialButton

/** Şeker buton gölgesinin yüksekliği: düğme bu kadar "kalın" görünür, basınca iner. */
private val Depth = 6.dp

/**
 * Şeker Bulut'un ana düğmesi: hap biçimli, alttan koyu marka gölgeli; basınca gölgesine iner ve hafifçe ezilip yaylanarak
 * geri çıkar. Material `Button` ile aynı kullanım (onClick, modifier, enabled, içerik).
 */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(
        targetValue = if (pressed && enabled) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
    )
    val brand = MaterialTheme.colorScheme.primary
    val ledge = if (enabled) brand.darken(0.32f) else Color.Transparent
    val depthPx = with(LocalDensity.current) { Depth.toPx() }
    val shape = RoundedCornerShape(percent = 50)
    // Dış kutu çağıranın boyutunu alır (ör. fillMaxWidth); düğme onu doldurur, gölge düğmenin altına taşar.
    Box(modifier.padding(bottom = Depth), propagateMinConstraints = true) {
        Box(Modifier.matchParentSize().offset(y = Depth).background(ledge, shape))
        MaterialButton(
            onClick = onClick,
            enabled = enabled,
            shape = shape,
            interactionSource = interaction,
            contentPadding = contentPadding,
            elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
            modifier = Modifier.graphicsLayer {
                translationY = press * (depthPx - 1f)
                scaleX = 1f + press * 0.03f
                scaleY = 1f - press * 0.06f
            },
            content = content,
        )
    }
}
