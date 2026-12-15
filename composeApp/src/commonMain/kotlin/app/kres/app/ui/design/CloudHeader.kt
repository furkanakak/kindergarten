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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.roundToInt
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
/** Bulut ölçeğinde hesaba katılan en geniş sütun: telefon genişliği (artifact 390, büyük telefonlar için pay). */
private val PhoneWidth = 480.dp

private const val CloudData = "M0 22a12 12 0 0 1 9-11.6A16 16 0 0 1 39 7a12 12 0 0 1 13 15z"
private val cloudPath: Path by lazy { PathParser().parsePathString(CloudData).toPath() }

/** Bulutu SVG birimlerinde ([x], [y], [scale]) çizer. */
private fun DrawScope.cloud(x: Float, y: Float, scale: Float, color: Color, alpha: Float) {
    withTransform({ translate(x, y); scale(scale, scale, Offset.Zero) }) { drawPath(cloudPath, color.copy(alpha = color.alpha * alpha)) }
}

/**
 * Büyük başlığın bulutları (artifact `RDECO`): 390×230'luk çizim sağ üste yaslı, alanı dolduracak kadar büyütülür.
 * Bulutlar yavaşça sağa sola süzülür (`drift`); en üstteki küçük bulut kaydırınca ([progress]) solar.
 *
 * Ölçek ve yer telefondakiyle aynıdır: çizim, yazıların durduğu sütunun (en çok [columnMax]) sağına yaslanır ve sütun
 * genişliği en çok telefon genişliği kadar hesaba katılır. Telefonda sütun ekranın kendisidir, sonuç eskisiyle aynıdır;
 * geniş ekranda bulutlar pencere genişliğiyle devleşmez, telefondaki boyutlarında başlık yazısının yanında durur.
 * [start] soldaki yüzen menünün genişliğidir (sütun onun sağındaki alanda ortalanır).
 */
@Composable
fun HeaderClouds(
    color: Color,
    progress: () -> Float,
    modifier: Modifier = Modifier,
    start: Dp = 0.dp,
    columnMax: Dp = 760.dp,
) {
    val drift = rememberInfiniteTransition()
    // Süzülme değerleri çizimde okunur (her karede yalnız yeniden çizim; sayfa yeniden oluşturulmaz).
    val da = drift.animateFloat(-14f, 16f, infiniteRepeatable(tween(9000, easing = FastOutSlowInEasing), RepeatMode.Reverse))
    val db = drift.animateFloat(-14f, 16f, infiniteRepeatable(tween(12000, easing = FastOutSlowInEasing), RepeatMode.Reverse))
    val dc = drift.animateFloat(16f, -14f, infiniteRepeatable(tween(10000, easing = FastOutSlowInEasing), RepeatMode.Reverse))
    Canvas(modifier.fillMaxSize()) {
        val a = da.value
        val b = db.value
        val c = dc.value
        val progress = progress() // çizim aşamasında okunur: kaydırırken yeniden oluşturma yok
        val left = start.toPx()
        val area = (size.width - left).coerceAtLeast(0f)
        val column = min(area, columnMax.toPx())
        val right = left + (area + column) / 2f
        val k = max(min(column, PhoneWidth.toPx()) / 390f, size.height / 230f)
        translate(right - 390f * k, 0f) {
            withTransform({ scale(k, k, Offset.Zero) }) {
                cloud(236f + a, 34f, 1.9f, color, 1f)
                cloud(24f + b, 128f, 1.15f, color, 0.7f)
                cloud(300f + c, 146f, 1f, color, 0.85f)
                cloud(150f + a, 6f - 60f * progress, 0.7f, color, 0.55f * (1f - progress).coerceIn(0f, 1f))
            }
        }
    }
}

/**
 * Küçük başlık çubuğunun bulutları (artifact `RTB`): çubuk inerken üç bulut yanlardan ve alttan yerine kayar.
 *
 * Çizim 390×100 birimdir ve alta yaslıdır. Telefonda (≈390 genişlik) artifact'teki gibi genişliğe göre ölçeklenir;
 * geniş ekranda yükseklikle sınırlanır ve bulutlar kenarlara yaslanır. (Önceden genişlikle büyütüldüğü için masaüstünde
 * çizim çubuğun çok üstüne taşıyor, kırpılınca küçük başlıkta hiç bulut görünmüyordu.)
 */
@Composable
private fun BarClouds(color: Color, shown: Boolean, modifier: Modifier = Modifier) {
    val l by animateFloatAsState(if (shown) 0f else -60f, tween(800, delayMillis = if (shown) 80 else 0, easing = KresEase))
    val r by animateFloatAsState(if (shown) 0f else 70f, tween(800, delayMillis = if (shown) 120 else 0, easing = KresEase))
    val m by animateFloatAsState(if (shown) 0f else 30f, tween(800, delayMillis = if (shown) 180 else 0, easing = KresEase))
    Canvas(modifier) {
        val k = max(size.height / 100f, min(size.width / 390f, size.height * 1.25f / 100f))
        val y0 = size.height - 100f * k
        // Bulutlar soldan, sağdan ve ortadan konumlanır; telefonda (genişlik = 390k) artifact'le aynı yerlere düşer.
        fun at(x: Float, y: Float, scale: Float, alpha: Float) = cloud(x, y0 + y * k, scale * k, color, alpha)
        at((-14f + l) * k, 44f, 1.25f, 0.9f)
        at(size.width - (390f - 300f - r) * k, 30f, 1.6f, 0.95f)
        at(size.width * 196f / 390f, 58f + m, 0.7f, 0.6f)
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

/** Sayfa başlığının ölçümleri (test ve ekran görüntüsü turu için okunur). */
object CloudHeaderTags {
    const val HEADER = "cloud-header"
    const val BAR = "cloud-bar"
    const val BAR_CLOUDS = "cloud-bar-clouds"
    const val HEADER_CLOUDS = "cloud-header-clouds"
    const val TITLE = "cloud-header-title"
}

/**
 * Büyük başlığın kaydırmayla toplanması. [offset] 0 (açık) ile [range] (toplanmış) arasındadır.
 *
 * İç içe kaydırma bağlantısı tam kullandığı kadarını tüketir:
 *  - içerik yukarı kayarken (delta < 0) önce başlık toplanır ([onPreScroll]); kalan delta içeriğe geçer;
 *  - aşağı kayarken önce içerik başına döner, artan delta başlığı açar ([onPostScroll]).
 * Dokunma, fare tekerleği (masaüstünde büyük ve kesikli adımlar) ve dokunmatik yüzey aynı yoldan gelir; jest ortasında
 * hiçbir şey kendiliğinden yerine oturmaz. Değer yalnızca yerleşim ve çizim aşamasında okunur: kaydırırken sayfa yeniden
 * oluşturulmaz.
 */
@Stable
class CloudHeaderState(initial: Float = 0f) {
    var offset by mutableFloatStateOf(initial)
        private set
    var range by mutableFloatStateOf(0f)
        internal set

    /** 0 açık, 1 toplanmış. */
    val fraction: Float get() = if (range <= 0f) 0f else (offset / range).coerceIn(0f, 1f)

    internal fun clampToRange() {
        offset = offset.coerceIn(0f, range.coerceAtLeast(0f))
    }

    /** Kaydırılamayan bir yerde (içerik başta ya da kısa) gelen tekerlek adımı: başlığı doğrudan açar ya da toplar. */
    internal fun scrollBy(dy: Float) {
        offset = (offset + dy).coerceIn(0f, range.coerceAtLeast(0f))
    }

    /** Son jestin yönü: > 0 açılıyor, < 0 toplanıyor. Jest bitince başlık bu yönde sonuna tamamlanır. */
    private var lastDirection = 0f

    /**
     * Jest (sürükleme ya da savurma) bitti: başlık yarıda kaldıysa son yönde tamamlanır. Başlık yalnız içerik başta
     * iken açıldığından ve içerik başlık toplanmadan kaymadığından, yarım başlık her zaman içerik baştayken olur;
     * açılış böylece her seferinde ilk hâline (tam yükseklik, tam görünür yazı) varır.
     */
    internal suspend fun settle() {
        val target = when {
            offset <= 0f || offset >= range -> return
            lastDirection > 0f -> 0f
            lastDirection < 0f -> range
            else -> if (offset < range / 2) 0f else range
        }
        androidx.compose.animation.core.animate(offset, target, animationSpec = tween(220, easing = FastOutSlowInEasing)) { v, _ ->
            offset = v.coerceIn(0f, range.coerceAtLeast(0f))
        }
    }

    internal val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            val dy = available.y
            if (dy != 0f) lastDirection = dy
            if (dy >= 0f || range <= 0f) return Offset.Zero
            val next = (offset - dy).coerceAtMost(range)
            val used = next - offset
            offset = next
            return Offset(0f, -used)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            val dy = available.y
            if (dy <= 0f || offset <= 0f) return Offset.Zero
            val next = (offset - dy).coerceAtLeast(0f)
            val used = offset - next
            offset = next
            return Offset(0f, used)
        }

        // Savurmanın hızı başlığa harcanmaz (içerik kullanır); hız tükenince ya da parmak kalkınca başlık tamamlanır.
        override suspend fun onPostFling(consumed: androidx.compose.ui.unit.Velocity, available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
            settle()
            return androidx.compose.ui.unit.Velocity.Zero
        }
    }

    companion object {
        val Saver = androidx.compose.runtime.saveable.Saver<CloudHeaderState, Float>({ it.offset }, { CloudHeaderState(it) })
    }
}

/**
 * Şeker Bulut sayfası: bulutlu büyük başlık (alt satır, başlık, isteğe bağlı ek içerik) içerikle birlikte kayar;
 * toplanınca bulutlu küçük başlık çubuğu yaylanarak iner, büyük başlık eğilip küçülerek solar
 * (artifact `.hd` / `.tb` / `.tb-deco`). Başlık zemini ekranın modül renginden ([headerColor]) açılır.
 *
 * Yerleşim: başlık üstte, içerik hemen altında. Kaydırınca başlık [CloudHeaderState] kadar yukarı itilir ve içerik
 * aynı miktarda yukarı yerleşir (yalnız yerleştirme aşaması; içerik yeniden ölçülmez). Başlık küçük çubuk
 * yüksekliğine kadar toplanır: zemini ve bulutları toplanmış hâlde de çubuğun arkasında durur.
 * [content] üst boşluk almaz (0); alttaki boşluklar sayfaya aittir.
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
    val start = LocalStartBarInset.current
    val hc = headerColor ?: brand.brand
    val hdbg = brand.header(hc)
    val cloud = brand.cloud(hc)
    val density = LocalDensity.current
    val top = topInset()
    val barHeight = top + 56.dp
    val barPx = with(density) { barHeight.roundToPx() }
    val state = rememberSaveable(saver = CloudHeaderState.Saver) { CloudHeaderState() }
    // Küçük çubuk, toplanma eşiği geçilince iner (artifact: 78'de iner, 54'te kalkar); kısa başlıkta eşik aralığa göre.
    val miniOn = with(density) { 78.dp.toPx() }
    val miniOff = with(density) { 54.dp.toPx() }
    var mini by rememberSaveable { mutableStateOf(false) }
    val wantMini by remember {
        derivedStateOf {
            val on = min(miniOn, state.range * 0.7f)
            val off = min(miniOff, state.range * 0.45f)
            when {
                state.range <= 0f -> false
                state.offset > on -> true
                state.offset < off -> false
                else -> null
            }
        }
    }
    LaunchedEffect(state) { snapshotFlow { wantMini }.collect { v -> if (v != null) mini = v } }
    // Başlığın büyük yazısı ilk 90 dp'de solar.
    val fadePx = with(density) { 90.dp.toPx() }
    val p = { (state.offset / fadePx).coerceIn(0f, 1f) }

    Box(
        modifier
            .fillMaxSize()
            .background(t.bg)
            .nestedScroll(state.connection)
            // Masaüstünde içerik başa dayanmışken (ya da kaydırılamıyorken) tekerlek olayı hiçbir kaydırıcıya ulaşmaz,
            // iç içe kaydırma da çağrılmaz; tüketilmemiş tekerlek adımı burada başlığa uygulanır.
            .pointerInput(state) {
                val step = 64.dp.toPx()
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        if (event.type != PointerEventType.Scroll) continue
                        val change = event.changes.firstOrNull() ?: continue
                        if (change.isConsumed) continue
                        val dy = change.scrollDelta.y
                        if (dy != 0f) {
                            state.scrollBy(dy * step)
                            change.consume()
                        }
                    }
                }
            },
    ) {
        androidx.compose.ui.layout.Layout(
            content = {
                // İçerik (geniş ekranda soldaki yüzen menünün yanından başlar)
                Box(Modifier.padding(start = start)) { content(PaddingValues(0.dp)) }
                // Büyük başlık
                Box(
                    Modifier
                        .fillMaxWidth()
                        .testTag(CloudHeaderTags.HEADER)
                        .clip(RoundedCornerShape(bottomStart = 40.dp, bottomEnd = 40.dp))
                        .background(hdbg),
                ) {
                    HeaderClouds(cloud, p, Modifier.matchParentSize().testTag(CloudHeaderTags.HEADER_CLOUDS), start = start)
                    Column(
                        Modifier.align(Alignment.TopCenter).padding(start = start).widthIn(max = 760.dp).fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = top + 60.dp, bottom = 26.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (subtitle != null) {
                            Text(
                                subtitle,
                                style = KresType.headerSub,
                                color = t.ink,
                                modifier = Modifier.graphicsLayer {
                                    val q = p()
                                    translationY = -14.dp.toPx() * q
                                    alpha = (0.9f * (1f - q * 1.4f)).coerceIn(0f, 1f)
                                },
                            )
                        }
                        Text(
                            title,
                            style = MaterialTheme.typography.headlineLarge,
                            color = t.ink,
                            modifier = Modifier
                                .semantics { heading() }
                                .testTag(CloudHeaderTags.TITLE)
                                .graphicsLayer {
                                    val q = p()
                                    transformOrigin = TransformOrigin(0f, 1f)
                                    translationY = -10.dp.toPx() * q
                                    rotationZ = -3f * q
                                    val sc = 1f - 0.22f * q
                                    scaleX = sc; scaleY = sc
                                    alpha = (1f - q * 1.15f).coerceIn(0f, 1f)
                                },
                        )
                        if (header != null) {
                            Box(Modifier.padding(top = 12.dp).graphicsLayer { alpha = (1f - p() * 1.4f).coerceIn(0f, 1f) }) {
                                CompositionLocalProvider(LocalContentColor provides t.ink) { header() }
                            }
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val loose = constraints.copy(minHeight = 0)
            val headerPlaceable = measurables[1].measure(loose)
            val range = (headerPlaceable.height - barPx).coerceAtLeast(0).toFloat()
            if (state.range != range) {
                state.range = range
                state.clampToRange()
            }
            // İçerik toplanmış başlığın altından ekranın sonuna kadar: açıkken alt kısmı ekranın dışında kalır
            // (başlık toplandıkça görünür). Yükseklik kaydırmayla değişmez, yeniden ölçme olmaz.
            val contentHeight = (constraints.maxHeight - barPx).coerceAtLeast(0)
            val contentPlaceable = measurables[0].measure(
                constraints.copy(minHeight = contentHeight, maxHeight = contentHeight),
            )
            layout(constraints.maxWidth, constraints.maxHeight) {
                val off = state.offset.roundToInt()
                contentPlaceable.place(0, headerPlaceable.height - off)
                headerPlaceable.place(0, -off)
            }
        }

        // Küçük başlık çubuğu
        val drop by animateFloatAsState(if (mini) 0f else -1.04f, tween(620, easing = KresEase))
        val titleAlpha by animateFloatAsState(if (mini) 1f else 0f, tween(200, delayMillis = if (mini) 60 else 0))
        val titleMove by animateFloatAsState(if (mini) 0f else 1f, tween(620, delayMillis = if (mini) 60 else 0, easing = KresEase))
        Box(Modifier.fillMaxWidth().height(barHeight).testTag(CloudHeaderTags.BAR)) {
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
                BarClouds(cloud, mini, Modifier.align(Alignment.BottomCenter).padding(start = start).fillMaxWidth().height(86.dp).testTag(CloudHeaderTags.BAR_CLOUDS))
            }
            Row(
                Modifier.fillMaxSize().padding(top = top, start = start + 10.dp, end = 8.dp),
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
                            val sc = 1f - 0.3f * titleMove
                            scaleX = sc; scaleY = sc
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
