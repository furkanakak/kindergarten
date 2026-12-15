package app.kres.app.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.mix

/** Alt menüde bir sekme: ikon ve ekran okuyucu için ad. */
data class NavItem(val icon: KI, val label: String)

/** Alt menünün kapladığı yükseklik (sistem çubuğu hariç): 58 bar + 16 alt boşluk + 12 nefes. */
val FloatingNavBarHeight: Dp = 86.dp

/** Bar üstünde duran FAB'ın bıraktığı ek yükseklik (52 + 12). */
val NavFabHeight: Dp = 64.dp

/** Yüzen alt menü varken sayfaların alttan bırakacağı boşluk; menü yoksa sıfır. */
val LocalBottomBarInset = staticCompositionLocalOf { 0.dp }

/**
 * Geniş ekranda soldaki yüzen menünün kapladığı genişlik; menü yoksa sıfır. Telefondaki alt menü gibi menü içeriğin
 * üstünde yüzer: sayfanın zemini ve bulutlu başlığı pencerenin kenarına kadar uzanır, yazı ve içerik bu kadar içeriden başlar.
 */
val LocalStartBarInset = staticCompositionLocalOf { 0.dp }

/**
 * Şeker Bulut alt menüsü (revizyon 2): ekranın altında yüzen 58 yüksekliğinde cam hap; yazı yok, seçili olmayan ikonlar
 * soluk. Seçili sekmenin arkasında içi boş cam küre kayar, kayarken ezilip esner (`sqm`); seçilen ikon jöle gibi zıplar.
 */
@Composable
fun FloatingNavBar(items: List<NavItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val brand = LocalBrand.current.brand
    val t = LocalSekerBulut.current
    val shape = RoundedCornerShape(29.dp)
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(start = 18.dp, end = 18.dp, bottom = 16.dp)) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(58.dp)
                .boxShadow(shape, t.deepShadow.copy(alpha = if (t.dark) 0.6f else 0.35f), blur = 24.dp, offsetY = 10.dp, spread = (-14).dp)
                .clip(shape)
                // Cam: arkadaki bulanıklık her platformda yok; içerik okunur kalsın diye yüzey biraz daha opak.
                .background(t.surface.copy(alpha = 0.82f))
                .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (t.dark) 0.06f else 0.35f), Color.Transparent)))
                .border(1.dp, Color.White.copy(alpha = if (t.dark) 0.12f else 0.55f), shape)
                .padding(horizontal = 4.dp)
                .selectableGroup(),
        ) {
            val slot = maxWidth / items.size.coerceAtLeast(1)
            val sphere = 40.dp
            val x by animateDpAsState(slot * selected + (slot - sphere) / 2, tween(500, easing = KresEase))
            val squash = remember { Animatable(1f) }
            LaunchedEffect(selected) {
                squash.snapTo(0f)
                squash.animateTo(1f, tween(680, easing = LinearEasing))
            }
            val (sx, sy) = squashScale(squash.value)
            Box(
                Modifier
                    .offset(x = x, y = 9.dp)
                    .size(sphere)
                    .graphicsLayer { scaleX = sx; scaleY = sy }
                    .clip(CircleShape)
                    .background(brand.copy(alpha = 0.09f))
                    .drawBehind {
                        drawCircle(
                            Brush.radialGradient(
                                0f to Color.Transparent, 0.52f to Color.Transparent, 1f to brand.copy(alpha = 0.22f),
                                center = center, radius = size.minDimension / 2,
                            ),
                        )
                        drawCircle(
                            Brush.radialGradient(
                                0f to Color.White.copy(alpha = 0.7f), 0.3f to Color.White.copy(alpha = 0.18f), 0.58f to Color.Transparent,
                                center = Offset(size.width * 0.32f, size.height * 0.26f), radius = size.minDimension * 0.75f,
                            ),
                        )
                        // Parlak yansıma: 11×6 elips, -24° eğik.
                        val hl = Offset(9.dp.toPx(), 6.dp.toPx())
                        rotate(-24f, pivot = hl + Offset(5.5.dp.toPx(), 3.dp.toPx())) {
                            drawOval(Color.White.copy(alpha = 0.65f), hl, Size(11.dp.toPx(), 6.dp.toPx()))
                        }
                    }
                    .border(1.dp, mix(brand, 0.32f, Color.White.copy(alpha = 0.7f)), CircleShape),
            )
            Row(Modifier.fillMaxWidth().fillMaxHeight()) {
                items.forEachIndexed { index, item ->
                    val on = index == selected
                    val jelly = remember { Animatable(1f) }
                    LaunchedEffect(on) {
                        if (on) {
                            jelly.snapTo(0f)
                            jelly.animateTo(1f, tween(600, easing = LinearEasing))
                        }
                    }
                    val (jx, jy) = jellyScale(jelly.value)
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
                            )
                            .semantics { contentDescription = item.label },
                        contentAlignment = Alignment.Center,
                    ) {
                        KIcon(
                            item.icon,
                            size = 23.dp,
                            desaturate = if (on) 1f else 0.35f,
                            modifier = Modifier.graphicsLayer {
                                alpha = if (on) 1f else 0.6f
                                scaleX = jx; scaleY = jy
                            },
                        )
                    }
                }
            }
        }
    }
}

/** `sqm`: kayarken küre ezilir (1.38, .74), esner (.9, 1.12), oturur. */
private fun squashScale(p: Float): Pair<Float, Float> = keyframe(
    p,
    floatArrayOf(0f, 0.28f, 0.58f, 0.8f, 1f),
    floatArrayOf(1f, 1.38f, 0.9f, 1.04f, 1f),
    floatArrayOf(1f, 0.74f, 1.12f, 0.97f, 1f),
)

/** `jelly`: ikon basılınca yayvanlaşıp uzar, sonra oturur. */
internal fun jellyScale(p: Float): Pair<Float, Float> = keyframe(
    p,
    floatArrayOf(0f, 0.3f, 0.5f, 0.7f, 1f),
    floatArrayOf(1f, 1.25f, 0.85f, 1.08f, 1f),
    floatArrayOf(1f, 0.75f, 1.15f, 0.95f, 1f),
)

private fun keyframe(p: Float, at: FloatArray, xs: FloatArray, ys: FloatArray): Pair<Float, Float> {
    val q = p.coerceIn(0f, 1f)
    for (i in 1 until at.size) {
        if (q <= at[i]) {
            val f = (q - at[i - 1]) / (at[i] - at[i - 1])
            val e = f * f * (3 - 2 * f)
            return (xs[i - 1] + (xs[i] - xs[i - 1]) * e) to (ys[i - 1] + (ys[i] - ys[i - 1]) * e)
        }
    }
    return 1f to 1f
}

/**
 * Alt menünün sağ üstünde duran yuvarlak artı (`#fab`): 52, alt menüdeki seçim küresiyle aynı parlak cam görünümü
 * (prototipteki `.t-a .fab`): marka renginde ışıklı küre, sol üstte parlak yansıma, ince beyaz halka, renkli gölge.
 * Açıkken artı 135° döner (×). Sayfaların kendi "ekle" düğmesi de aynı görünümü kullanır.
 */
@Composable
fun NavFab(open: Boolean, onClick: () -> Unit, label: String, modifier: Modifier = Modifier, icon: KI = KI.Plus) {
    val b = LocalBrand.current
    val brand = b.brand
    // Artı açılınca dönerek × olur; başka ikonlar (ör. hızlı işlemler şimşeği) açıkken × gösterir.
    val turns = icon == KI.Plus
    val rot by animateFloatAsState(if (open && turns) 135f else 0f, tween(450, easing = KresEase))
    val shown = if (open && !turns) KI.X else icon
    Box(
        modifier
            .size(54.dp)
            .boxShadow(CircleShape, brand.copy(alpha = 0.9f), blur = 22.dp, offsetY = 10.dp, spread = (-8).dp)
            .clip(CircleShape)
            .drawBehind {
                val r = size.minDimension / 2
                // Küre: sol üstten ışık alan marka rengi (radial-gradient 34% 28%).
                drawCircle(
                    Brush.radialGradient(
                        0f to mix(brand, 0.25f, Color.White),
                        0.20f to mix(brand, 0.75f, Color.White),
                        0.55f to brand,
                        1f to mix(brand, 0.62f, Color.Black),
                        center = Offset(size.width * 0.34f, size.height * 0.28f),
                        radius = r * 1.45f,
                    ),
                )
                // Alt kenarda içe gölge, üstte yumuşak parlaklık.
                drawCircle(
                    Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.18f)),
                )
                // Parlak yansıma: 16×9 elips, -24° eğik (`.nv-ind::after`).
                val hl = Offset(11.dp.toPx(), 7.dp.toPx())
                rotate(-24f, pivot = hl + Offset(8.dp.toPx(), 4.5.dp.toPx())) {
                    drawOval(Color.White.copy(alpha = 0.6f), hl, Size(16.dp.toPx(), 9.dp.toPx()))
                }
            }
            .border(1.5.dp, Color.White.copy(alpha = 0.55f), CircleShape)
            .pressScale(0.9f, onClick)
            .semantics { contentDescription = label }
            .testTag(navFabTag(icon)),
        contentAlignment = Alignment.Center,
    ) {
        KIcon(shown, size = 24.dp, tint = Color.White, color = Color.White, modifier = Modifier.graphicsLayer { rotationZ = rot })
    }
}

/** Yuvarlak düğmenin test etiketi: hangi ikonla çizildiğini söyler (ör. `fab-Quick`, `fab-Plus`). */
fun navFabTag(icon: KI): String = "fab-${icon.name}"
