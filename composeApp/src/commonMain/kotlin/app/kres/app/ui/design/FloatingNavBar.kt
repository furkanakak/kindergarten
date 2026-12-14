package app.kres.app.ui.design

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.kres.app.ui.theme.LocalSekerBulut

/** Alt menüde bir sekme: simge ve ekran okuyucu için ad. */
data class NavItem(val icon: ImageVector, val label: String)

/**
 * Şeker Bulut alt menüsü: ekranın altında yüzen, yarı saydam hap. Seçili sekmenin arkasında içi boş, parlak bir küre
 * yaylanarak (hafifçe taşıp) yerine oturur; seçili olmayan simgeler soluktur. Yazı yoktur; adlar ekran okuyucuya söylenir.
 */
@Composable
fun FloatingNavBar(items: List<NavItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val brand = MaterialTheme.colorScheme.primary
    val tokens = LocalSekerBulut.current
    val shape = RoundedCornerShape(29.dp)
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(start = 18.dp, end = 18.dp, bottom = 16.dp, top = 6.dp)) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(58.dp)
                .shadow(14.dp, shape, ambientColor = tokens.shadow, spotColor = tokens.shadow)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f), shape)
                .border(1.dp, Color.White.copy(alpha = 0.6f), shape),
        ) {
            val slot = maxWidth / items.size.coerceAtLeast(1)
            val sphere = 40.dp
            val x by animateDpAsState(
                targetValue = slot * selected + (slot - sphere) / 2,
                animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow),
            )
            // İçi boş cam küre: üstte parlak bir lekeyle markanın açık tonu.
            Box(
                Modifier
                    .offset(x = x, y = 9.dp)
                    .size(sphere)
                    .drawBehind {
                        drawCircle(
                            Brush.radialGradient(
                                0f to Color.White.copy(alpha = 0.7f),
                                0.3f to Color.White.copy(alpha = 0.18f),
                                0.58f to Color.Transparent,
                                1f to brand.copy(alpha = 0.22f),
                                center = Offset(size.width * 0.32f, size.height * 0.26f),
                                radius = size.minDimension,
                            ),
                        )
                    }
                    .background(brand.copy(alpha = 0.09f), CircleShape)
                    .border(1.dp, brand.copy(alpha = 0.32f), CircleShape),
            )
            Row(Modifier.fillMaxWidth().fillMaxHeight()) {
                items.forEachIndexed { index, item ->
                    val on = index == selected
                    val pop by animateFloatAsState(if (on) 1.08f else 1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium))
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .selectable(
                                selected = on,
                                onClick = { onSelect(index) },
                                role = Role.Tab,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            item.icon,
                            contentDescription = item.label,
                            tint = if (on) brand else tokens.muted,
                            modifier = Modifier.size(23.dp).scale(pop).alpha(if (on) 1f else 0.7f),
                        )
                    }
                }
            }
        }
    }
}
