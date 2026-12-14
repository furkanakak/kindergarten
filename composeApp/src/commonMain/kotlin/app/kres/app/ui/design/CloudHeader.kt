package app.kres.app.ui.design

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min

/** Artifact'teki bulut yolu (`CLD`): 52×22'lik yumuşak bulut. */
private const val CloudData = "M0 22a12 12 0 0 1 9-11.6A16 16 0 0 1 39 7a12 12 0 0 1 13 15z"
private val cloudPath: Path by lazy { PathParser().parsePathString(CloudData).toPath() }

/** Bulutu SVG birimlerinde ([x], [y], [scale]) çizer. */
private fun DrawScope.cloud(x: Float, y: Float, scale: Float, color: Color, alpha: Float) {
    withTransform({ translate(x, y); scale(scale, scale, Offset.Zero) }) { drawPath(cloudPath, color.copy(alpha = color.alpha * alpha)) }
}

/**
 * Büyük başlığın bulutları (artifact `RDECO`): 390×230'luk çizim sağ üste yaslı, alanı dolduracak kadar büyütülür.
 * Bulutlar yavaşça sağa sola süzülür (`drift`); en üstteki küçük bulut kaydırınca ([progress]) solar.
 */
@Composable
fun HeaderClouds(color: Color, progress: Float, modifier: Modifier = Modifier) {
    val drift = rememberInfiniteTransition()
    val a by drift.animateFloat(-14f, 16f, infiniteRepeatable(tween(9000, easing = FastOutSlowInEasing), RepeatMode.Reverse))
    val b by drift.animateFloat(-14f, 16f, infiniteRepeatable(tween(12000, easing = FastOutSlowInEasing), RepeatMode.Reverse))
    val c by drift.animateFloat(16f, -14f, infiniteRepeatable(tween(10000, easing = FastOutSlowInEasing), RepeatMode.Reverse))
    Canvas(modifier.fillMaxSize()) {
        val k = max(size.width / 390f, size.height / 230f)
        translate(size.width - 390f * k, 0f) {
            withTransform({ scale(k, k, Offset.Zero) }) {
                cloud(236f + a, 34f, 1.9f, color, 1f)
                cloud(24f + b, 128f, 1.15f, color, 0.7f)
                cloud(300f + c, 146f, 1f, color, 0.85f)
                cloud(150f + a, 6f - 60f * progress, 0.7f, color, 0.55f * (1f - progress).coerceIn(0f, 1f))
            }
        }
    }
}

/** Küçük başlık çubuğunun bulutları (artifact `RTB`): çubuk inerken üç bulut yanlardan ve alttan yerine kayar. */
@Composable
private fun BarClouds(color: Color, shown: Boolean, modifier: Modifier = Modifier) {
    val l by animateFloatAsState(if (shown) 0f else -60f, tween(800, delayMillis = if (shown) 80 else 0, easing = KresEase))
    val r by animateFloatAsState(if (shown) 0f else 70f, tween(800, delayMillis = if (shown) 120 else 0, easing = KresEase))
    val m by animateFloatAsState(if (shown) 0f else 30f, tween(800, delayMillis = if (shown) 180 else 0, easing = KresEase))
    Canvas(modifier) {
        // 390×100, yatayda ortalı, alta yaslı.
        val k = max(size.width / 390f, size.height / 100f)
        translate((size.width - 390f * k) / 2f, size.height - 100f * k) {
            withTransform({ scale(k, k, Offset.Zero) }) {
                cloud(-14f + l, 44f, 1.25f, color, 0.9f)
                cloud(300f + r, 30f, 1.6f, color, 0.95f)
                cloud(196f, 58f + m, 0.7f, color, 0.6f)
            }
        }
    }
}

/** Başlık çubuğundaki düğme (`.tb-b`): 44×44, 14 köşe, yarı saydam yüzey; [dot] okunmamış noktası. */
@Composable
fun TopBarButton(icon: KI, contentDescription: String, onClick: () -> Unit, dot: Boolean = false) {
    val t = LocalSekerBulut.current
    val shape = RoundedCornerShape(14.dp)
    Box(Modifier.size(44.dp)) {
        Box(
            Modifier
                .matchParentSize()
                .boxShadow(shape, t.deepShadow.copy(alpha = 0.4f), blur = 10.dp, offsetY = 4.dp, spread = (-6).dp)
                .clip(shape)
                .background(t.surface.copy(alpha = 0.8f))
                .pressScale(0.92f, onClick)
                .semantics { this.contentDescription = contentDescription },
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(LocalContentColor provides t.ink) { KIcon(icon, size = 24.dp) }
        }
        if (dot) {
            // 10'luk kırmızı nokta, çevresinde 2'lik yüzey halkası (`.dotn`).
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = (-7).dp, y = 6.dp).size(14.dp)
                    .background(t.surface, CircleShape).padding(2.dp).background(t.danger, CircleShape),
            )
        }
    }
}

/** Ekranın üst boşluğu (`--top`): durum çubuğu kadar, yoksa 12. */
@Composable
fun topInset(): Dp = max(WindowInsets.statusBars.asPaddingValues().calculateTopPadding(), 12.dp)

/** Bildirim kuyruğu: [ToastHost] üstten yaylanarak iner, 2.2 sn sonra geri çıkar. */
class ToastState {
    internal var text by mutableStateOf<String?>(null)
    internal var icon by mutableStateOf(KI.Okay)
    internal var serial by mutableIntStateOf(0)

    fun show(message: String, icon: KI = KI.Okay) {
        text = message
        this.icon = icon
        serial++
    }
}

/** Sekme kabuğunun bildirimi; sayfalar kendi bildirimini de gösterebilir. */
val LocalToast = staticCompositionLocalOf<ToastState?> { null }

/** Bildirim (`#toast`): üstte ortada, hap biçimli yüzey; solda ikon, 14.5 kalın yazı. Yukarıdan yaylanarak iner. */
@Composable
fun BoxScope.ToastHost(state: ToastState, top: Dp) {
    val t = LocalSekerBulut.current
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(state.serial) {
        if (state.serial == 0) return@LaunchedEffect
        visible = true
        delay(2200)
        visible = false
    }
    val y by animateFloatAsState(if (visible) 0f else 1f, tween(550, easing = KresEase))
    val text = state.text ?: return
    val shape = RoundedCornerShape(percent = 50)
    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth(0.88f).padding(top = top + 8.dp), contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier
                .graphicsLayer { translationY = -y * (size.height * 1.6f + (top + 8.dp).toPx()) }
                .boxShadow(shape, Color(0x59000000), blur = 30.dp, offsetY = 14.dp, spread = (-12).dp)
                .clip(shape)
                .background(t.surface)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(start = 12.dp, end = 18.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            KIcon(state.icon, size = 26.dp)
            Text(text, style = KresType.toast, color = t.ink)
        }
    }
}

/**
 * Şeker Bulut sayfası: bulutlu büyük başlık (alt satır, başlık, isteğe bağlı ek içerik) içerikle birlikte kayar;
 * 78'i geçince bulutlu küçük başlık çubuğu yaylanarak iner, büyük başlık eğilip küçülerek solar
 * (artifact `.hd` / `.tb` / `.tb-deco`). Başlık zemini ekranın modül renginden ([headerColor]) açılır.
 *
 * İçerik kendi kaydırmasını yapar; ilettiği kaydırmayla başlık yukarı itilir. [content] üst boşluğu alır.
 */
@Composable
fun CloudPage(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    headerColor: Color? = null,
    onBack: (() -> Unit)? = null,
    backLabel: String = "Geri",
    actions: @Composable RowScope.() -> Unit = {},
    header: (@Composable () -> Unit)? = null,
    toast: ToastState = remember { ToastState() },
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val t = LocalSekerBulut.current
    val brand = LocalBrand.current
    val hc = headerColor ?: brand.brand
    val hdbg = brand.header(hc)
    val cloud = brand.cloud(hc)
    val density = LocalDensity.current
    val top = topInset()
    val barHeight = top + 56.dp
    var headerPx by remember { mutableIntStateOf(0) }
    // İçeriğin kaydırma konumu (rememberScrollState / LazyListState) sekme değişince geri yüklenir; başlığın daralması da
    // onunla birlikte geri gelmeli, yoksa içerik başlığın altında kalır.
    var offset by rememberSaveable { mutableFloatStateOf(0f) }
    var mini by rememberSaveable { mutableStateOf(false) }
    // Büyük başlık prototipteki gibi tamamen kayıp gider; daraldığında yalnızca küçük bulutlu çubuk kalır. Başlık çubuk
    // yüksekliğinde bırakılırsa 40'lık yuvarlak alt kenarı çubuğun altından görünür ve iki katlı ağır bir blok oluşur.
    val maxCollapse = headerPx.toFloat()
    val limit by rememberUpdatedState(maxCollapse)
    val off = offset.coerceAtMost(maxCollapse)
    val p = (off / with(density) { 90.dp.toPx() }).coerceIn(0f, 1f)
    val miniOn = with(density) { 78.dp.toPx() }
    val miniOff = with(density) { 54.dp.toPx() }
    if (!mini && off > miniOn) mini = true else if (mini && off < miniOff) mini = false

    val connection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y >= 0f) return Offset.Zero
                val current = offset.coerceAtMost(limit)
                val take = max(available.y, -(limit - current))
                offset = current - take
                return Offset(0f, take)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y <= 0f) return Offset.Zero
                val current = offset.coerceAtMost(limit)
                val take = min(available.y, current)
                offset = current - take
                return Offset(0f, take)
            }
        }
    }

    Box(modifier.fillMaxSize().background(t.bg).nestedScroll(connection)) {
        val visibleHeader = with(density) { (headerPx - off).coerceAtLeast(0f).toDp() }
        // İçerik, görünen başlık kadar aşağıdan başlar; başlık gidince opak çubuğun altından kayar (`.scr` içindeki `.tb`).
        content(PaddingValues(top = visibleHeader))

        // Büyük başlık
        Box(
            Modifier
                .fillMaxWidth()
                .graphicsLayer { translationY = -off }
                .onSizeChanged { headerPx = it.height }
                .clip(RoundedCornerShape(bottomStart = 40.dp, bottomEnd = 40.dp))
                .background(hdbg),
        ) {
            HeaderClouds(cloud, p, Modifier.matchParentSize())
            Column(
                Modifier.align(Alignment.TopCenter).widthIn(max = 760.dp).fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = top + 60.dp, bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = KresType.headerSub,
                        color = t.ink,
                        modifier = Modifier.graphicsLayer {
                            translationY = -14.dp.toPx() * p
                            alpha = (0.9f * (1f - p * 1.4f)).coerceIn(0f, 1f)
                        },
                    )
                }
                Text(
                    title,
                    style = MaterialTheme.typography.headlineLarge,
                    color = t.ink,
                    modifier = Modifier
                        .semantics { heading() }
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 1f)
                            translationY = -10.dp.toPx() * p
                            rotationZ = -3f * p
                            val s = 1f - 0.22f * p
                            scaleX = s; scaleY = s
                            alpha = (1f - p * 1.15f).coerceIn(0f, 1f)
                        },
                )
                if (header != null) {
                    Box(Modifier.padding(top = 12.dp).graphicsLayer { alpha = (1f - p * 1.4f).coerceIn(0f, 1f) }) {
                        CompositionLocalProvider(LocalContentColor provides t.ink) { header() }
                    }
                }
            }
        }

        // Küçük başlık çubuğu
        val drop by animateFloatAsState(if (mini) 0f else -1.04f, tween(620, easing = KresEase))
        val titleAlpha by animateFloatAsState(if (mini) 1f else 0f, tween(200, delayMillis = if (mini) 60 else 0))
        val titleMove by animateFloatAsState(if (mini) 0f else 1f, tween(620, delayMillis = if (mini) 60 else 0, easing = KresEase))
        Box(Modifier.fillMaxWidth().height(barHeight)) {
            val barShape = RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)
            Box(
                Modifier
                    .fillMaxWidth()
                    // `.tb-deco{top:-30px}`: zemin çubuğun 30 üstünden başlar (yaylanırken boşluk görünmesin). Kap çubuk
                    // yüksekliğinde olduğundan sınırı aşmasına izin verilir; yoksa zemin 30 kısa kalır ve yazı kenara biner.
                    .wrapContentHeight(Alignment.Top, unbounded = true)
                    .height(barHeight + 30.dp)
                    .offset(y = (-30).dp)
                    .graphicsLayer { translationY = drop * size.height }
                    .boxShadow(barShape, t.deepShadow.copy(alpha = if (t.dark) 0.8f else 0.55f), blur = 22.dp, offsetY = 10.dp, spread = (-14).dp)
                    .clip(barShape)
                    .background(hdbg),
            ) {
                BarClouds(cloud, mini, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(86.dp))
            }
            Row(
                Modifier.fillMaxSize().padding(top = top, start = 10.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (onBack != null) TopBarButton(KI.Back, backLabel, onBack)
                Text(
                    title,
                    style = KresType.barTitle,
                    color = t.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 6.dp)
                        .graphicsLayer {
                            alpha = titleAlpha
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            translationY = 16.dp.toPx() * titleMove
                            val s = 1f - 0.3f * titleMove
                            scaleX = s; scaleY = s
                            rotationZ = -4f * titleMove
                        },
                )
                actions()
            }
        }
        ToastHost(toast, top)
        overlay()
    }
}
