package app.kres.app.ui.design

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.mix

/** Şeker Bulut'un yaylı hareketi (`--ease: cubic-bezier(.34,1.56,.64,1)`): hafifçe taşıp yerine oturur. */
val KresEase = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)

/** Ekran geçişi süresi (`T.a.dur`). */
const val KresDuration = 620

/** Ölçüler (artifact `app.css` › `.t-a`). */
object KresDims {
    /** Kart köşesi (`--r`). */
    val card = 26.dp
    /** Kutucuk, satır ve modül köşesi (`--rs`). */
    val tile = 20.dp
    /** İstatistik köşesi. */
    val stat = 22.dp
    /** Giriş alanı köşesi (`--fr`). */
    val field = 18.dp
    /** Ekran kenar boşluğu (`.pad`). */
    val screen = 18.dp
    /** Bölümler arası boşluk (`.pad` gap). */
    val gap = 18.dp
}

private val Pill = RoundedCornerShape(percent = 50)

// ---------------------------------------------------------------------------------------------------------- kartlar

/**
 * Kart (`.card`): yüzey zemin, 26 köşe, 16 iç boşluk, içerik arası 10, yumuşak pembe-mor gölge.
 * [tint] verilirse vurgu kartıdır (`.card.tint`): zemin o rengin %12'si (verilmezse markanın).
 */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    tint: Color? = null,
    flat: Boolean = false,
    padding: PaddingValues = PaddingValues(16.dp),
    spacing: Dp = 10.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = LocalSekerBulut.current
    val shape = RoundedCornerShape(KresDims.card)
    val bg = if (tint != null) mix(tint, 0.12f, tokens.surface) else tokens.surface
    Column(
        modifier
            .fillMaxWidth()
            .then(if (flat || tint != null) Modifier else Modifier.cardShadow(shape, tokens.shadow))
            .clip(shape)
            .background(bg)
            .then(if (onClick != null) Modifier.pressScale(0.98f, onClick) else Modifier)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        CompositionLocalProvider(LocalContentColor provides tokens.ink) { content() }
    }
}

/** Basınca hafifçe küçülen tıklanabilir alan (`:active{transform:scale(...)}`). */
@Composable
fun Modifier.pressScale(scale: Float, onClick: () -> Unit, enabled: Boolean = true, role: Role = Role.Button): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) scale else 1f, tween(300, easing = KresEase))
    return this
        .graphicsLayer { scaleX = s; scaleY = s }
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = role, onClick = onClick)
}

/**
 * Liste satırı (`.tile`): 46'lık renkli ikon kutusu, başlık (Baloo 15.5), alt metin, sağda ek ve ok.
 * [leading] verilirse ikon yerine o çizilir (ör. fotoğraf).
 */
@Composable
fun Tile(
    title: String,
    modifier: Modifier = Modifier,
    icon: KI? = null,
    color: Color? = null,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    end: (@Composable RowScope.() -> Unit)? = null,
    showChevron: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val tokens = LocalSekerBulut.current
    val brand = LocalBrand.current
    val cx = color ?: icon?.let { ModuleColors.of(it, brand) } ?: brand.brand
    val shape = RoundedCornerShape(KresDims.tile)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .cardShadow(shape, tokens.shadow)
            .clip(shape)
            .background(tokens.surface)
            .then(if (onClick != null) Modifier.pressScale(0.98f, onClick) else Modifier)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (leading != null) {
            leading()
        } else if (icon != null) {
            Box(
                Modifier.size(46.dp).background(mix(cx, 0.20f, tokens.surface), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) { KIcon(icon, size = 26.dp, color = color) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = tokens.ink)
            if (subtitle != null) Text(subtitle, style = KresType.tileSub, color = tokens.muted)
        }
        if (end != null || (showChevron && onClick != null)) {
            CompositionLocalProvider(LocalContentColor provides tokens.muted) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    end?.invoke(this)
                    if (showChevron && onClick != null) KIcon(KI.Chev, size = 18.dp)
                }
            }
        }
    }
}

/** Rozet türleri (`.badge`, `.ok`, `.warn`, `.bad`, `.info`). */
enum class BadgeKind { Neutral, Ok, Warn, Bad, Info }

/** Küçük durum rozeti: 12 Nunito 800, hap biçimi. */
@Composable
fun Badge(text: String, kind: BadgeKind = BadgeKind.Neutral, modifier: Modifier = Modifier) {
    val t = LocalSekerBulut.current
    val b = LocalBrand.current
    val (bg, fg) = when (kind) {
        BadgeKind.Neutral -> t.surface2 to t.ink
        BadgeKind.Ok -> mix(t.ok, 0.18f, t.surface) to mix(t.ok, 0.70f, t.ink)
        BadgeKind.Warn -> mix(t.c2, 0.30f, t.surface) to mix(t.c2, 0.35f, t.ink)
        BadgeKind.Bad -> mix(t.danger, 0.16f, t.surface) to mix(t.danger, 0.80f, t.ink)
        BadgeKind.Info -> b.soft to b.ink
    }
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = fg,
        maxLines = 1,
        modifier = modifier.background(bg, Pill).padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** İstatistik kutusu (`.stat`): renkli zemin, büyük sayı, etiket; isteğe bağlı ikon. */
@Composable
fun Stat(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    color: Color? = null,
    icon: KI? = null,
    onClick: (() -> Unit)? = null,
) {
    val t = LocalSekerBulut.current
    val cx = color ?: icon?.let { moduleColor(it) } ?: LocalBrand.current.brand
    Column(
        modifier
            .clip(RoundedCornerShape(KresDims.stat))
            .background(mix(cx, 0.16f, t.surface))
            .then(if (onClick != null) Modifier.pressScale(0.97f, onClick) else Modifier)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (icon != null) KIcon(icon, size = 28.dp, color = color)
        Text(value, style = KresType.statValue, color = t.ink, maxLines = 1)
        Text(label, style = KresType.statLabel, color = t.muted)
    }
}

/** İnce ilerleme çubuğu (`.prog`): 12 yükseklik, açılışta dolarak gelir. */
@Composable
fun Progress(fraction: Float, modifier: Modifier = Modifier, color: Color? = null) {
    val t = LocalSekerBulut.current
    val c = color ?: LocalBrand.current.brand
    val anim = remember { Animatable(0f) }
    LaunchedEffect(fraction) { anim.animateTo(fraction.coerceIn(0f, 1f), tween(1000, delayMillis = 250, easing = KresEase)) }
    Box(modifier.fillMaxWidth().height(12.dp).clip(Pill).background(t.surface2)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(anim.value.coerceIn(0f, 1f)).clip(Pill).background(c))
    }
}

// --------------------------------------------------------------------------------------------------------- düğmeler

/** Düğme türleri: birincil, ikincil (açık marka), metin, tehlike, nötr (`.btn.p/.s/.t/.d/.g`). */
enum class ButtonKind { Primary, Secondary, Text, Danger, Neutral }

/**
 * Şeker düğme (`.btn`): hap biçimli, Baloo 16/700; altında kendi renginden bir "kalınlık" (gölge) vardır, basınca
 * düğme gölgesine iner ve hafifçe ezilip yaylanarak geri çıkar. [small] 40 yükseklik, [iconOnly] kare.
 */
@Composable
fun KButton(
    text: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Primary,
    icon: KI? = null,
    small: Boolean = false,
    fill: Boolean = false,
    enabled: Boolean = true,
    loading: Boolean = false,
    contentDescription: String? = null,
) {
    val t = LocalSekerBulut.current
    val b = LocalBrand.current
    val (bg, fg) = when (kind) {
        ButtonKind.Primary -> b.brand to b.onBrand
        ButtonKind.Secondary -> b.soft to b.ink
        ButtonKind.Text -> Color.Transparent to b.ink
        ButtonKind.Danger -> t.danger to Color.White
        ButtonKind.Neutral -> t.surface to t.ink
    }
    val (ledge, depth) = when (kind) {
        ButtonKind.Primary -> mix(b.brand, 0.70f, Color.Black) to 6.dp
        ButtonKind.Secondary -> mix(b.brand, 0.26f, t.surface) to 5.dp
        ButtonKind.Danger -> mix(t.danger, 0.70f, Color.Black) to 6.dp
        ButtonKind.Neutral -> t.line to 5.dp
        ButtonKind.Text -> Color.Transparent to 0.dp
    }
    val active = enabled && !loading
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed && active) 1f else 0f, tween(350, easing = KresEase))
    val height = if (small) 40.dp else 50.dp
    val iconOnly = text == null
    Box(
        modifier
            .then(if (fill) Modifier.fillMaxWidth() else Modifier)
            .padding(bottom = depth)
            .alpha(if (enabled) 1f else 0.45f)
            .graphicsLayer {
                translationY = press * 5.dp.toPx()
                if (kind != ButtonKind.Text) {
                    scaleX = 1f + press * 0.03f
                    scaleY = 1f - press * 0.06f
                }
            }
            .drawBehind {
                if (depth > 0.dp) {
                    val r = CornerRadius(size.height / 2)
                    // Basınca gölge 1px'e iner ve kaybolur.
                    val d = depth.toPx() * (1 - press) + press * 1.dp.toPx()
                    drawRoundRect(ledge.copy(alpha = ledge.alpha * (1 - press)), topLeft = androidx.compose.ui.geometry.Offset(0f, d), size = size, cornerRadius = r)
                }
            }
            .clip(Pill)
            .background(bg)
            .clickable(interactionSource = interaction, indication = null, enabled = active, role = Role.Button, onClick = onClick)
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier)
            .height(height)
            .then(if (iconOnly) Modifier.width(height) else Modifier.padding(horizontal = if (small) 14.dp else 22.dp)),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides fg) {
            if (loading) {
                Spinner(fg)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (icon != null) KIcon(icon, size = 22.dp, color = if (icon.isLine) null else fg, tint = fg)
                    if (text != null) {
                        Text(
                            text,
                            style = if (small) KresType.buttonSmall else MaterialTheme.typography.labelLarge,
                            color = fg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Düğme içindeki dönen halka (`.btn .spin`). */
@Composable
fun Spinner(color: Color, size: Dp = 20.dp) {
    val angle by androidx.compose.animation.core.rememberInfiniteTransition().animateFloat(
        0f, 360f, androidx.compose.animation.core.infiniteRepeatable(tween(700, easing = LinearEasing)),
    )
    Box(
        Modifier.size(size).graphicsLayer { rotationZ = angle }.drawBehind {
            val w = 3.dp.toPx()
            drawArc(color, startAngle = 0f, sweepAngle = 270f, useCenter = false, topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2), size = androidx.compose.ui.geometry.Size(this.size.width - w, this.size.height - w), style = androidx.compose.ui.graphics.drawscope.Stroke(w))
        },
    )
}

/** Metin bağlantısı (`.link`): marka koyusu, 14 Nunito 800. */
@Composable
fun KLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.heightIn(min = 40.dp).pressScale(0.96f, onClick), contentAlignment = Alignment.Center) {
        Text(text, style = KresType.link, color = LocalBrand.current.ink)
    }
}

// ------------------------------------------------------------------------------------------------- çip ve sekmeler

/**
 * Çip (`.chip`): 40 yükseklik, kenarsız, açık zemin (`surface2`); seçilince düz marka rengine dolar ve balon gibi
 * şişip yerine oturur (`cpop2`). Basınca hafifçe küçülür.
 */
@Composable
fun KChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: KI? = null,
    leading: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    role: Role = Role.Checkbox,
) {
    val t = LocalSekerBulut.current
    val b = LocalBrand.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pop = remember { Animatable(1f) }
    var first by remember { androidx.compose.runtime.mutableStateOf(true) }
    LaunchedEffect(selected) {
        if (first) { first = false; return@LaunchedEffect }
        if (selected) {
            pop.animateTo(1f, keyframes { durationMillis = 420; 1.12f at 168 using KresEase; 0.96f at 294 using KresEase; 1f at 420 })
        }
    }
    val pressScale by animateFloatAsState(if (pressed) 0.95f else 1f, tween(300, easing = KresEase))
    val bg by animateColorAsState(if (selected) b.brand else t.surface2, tween(300))
    val fg by animateColorAsState(if (selected) b.onBrand else t.ink, tween(300))
    Row(
        modifier
            .graphicsLayer { val s = pop.value * pressScale; scaleX = s; scaleY = s }
            .alpha(if (enabled) 1f else 0.5f)
            .clip(Pill)
            .background(bg)
            .selectable(selected = selected, enabled = enabled, role = role, interactionSource = interaction, indication = null, onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides fg) {
            leading?.invoke()
            if (icon != null) KIcon(icon, size = 18.dp, tint = fg)
            Text(text, style = KresType.chip, color = fg, maxLines = 1)
        }
    }
}

/** Yatay kayan çip satırı (`.chips`): aralık 8; ekranın kenar boşluğu içinde başlar. */
@Composable
fun ChipRow(modifier: Modifier = Modifier, contentPadding: Dp = 0.dp, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = contentPadding, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * Sekmeler (`.tabs`): açık zeminli hap (`surface2`), seçili sekmenin arkasında düz marka renginde bir hap yaylanarak
 * kayar; seçili yazı marka üstü renkte, diğerleri soluk.
 */
@Composable
fun KTabs(titles: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val t = LocalSekerBulut.current
    val b = LocalBrand.current
    BoxWithConstraints(modifier.fillMaxWidth().background(t.surface2, Pill).padding(4.dp)) {
        val n = titles.size.coerceAtLeast(1)
        val gap = 4.dp
        val slot = (maxWidth - gap * (n - 1)) / n
        val x by animateDpAsState((slot + gap) * selected, tween(450, easing = KresEase))
        Box(Modifier.offset(x = x).width(slot).height(44.dp).background(b.brand, Pill))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            titles.forEachIndexed { index, title ->
                val on = index == selected
                val color by animateColorAsState(if (on) b.onBrand else t.muted, tween(300))
                Box(
                    Modifier.weight(1f).height(44.dp).clip(Pill)
                        .selectable(on, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onSelect(index) }
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    // Uzun çevirilerde (ör. İngilizce) kırpmak yerine 11'e kadar küçülür.
                    BasicText(
                        title,
                        style = KresType.tab.copy(color = color),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = KresType.tab.fontSize, stepSize = 0.5.sp),
                    )
                }
            }
        }
    }
}

// --------------------------------------------------------------------------------------------------- bölüm, etiket

/** Bölüm (`.sec`): 20'lik başlık, sağda isteğe bağlı bağlantı, altında 12 aralıkla içerik. */
@Composable
fun Section(
    title: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = LocalSekerBulut.current.ink, modifier = Modifier.weight(1f))
            action?.invoke()
        }
        content()
    }
}

/** Alan etiketi (`.lbl`): 13 Nunito 800, soluk. */
@Composable
fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = LocalSekerBulut.current.muted, modifier = modifier)
}

/** Açıklama notu (`.note`): 12.5, soluk. */
@Composable
fun Note(text: String, modifier: Modifier = Modifier, center: Boolean = false) {
    Text(
        text,
        style = KresType.note,
        color = LocalSekerBulut.current.muted,
        modifier = modifier,
        textAlign = if (center) androidx.compose.ui.text.style.TextAlign.Center else null,
    )
}

/** Satırlar halinde ad ve değer (`.kv`): ad soluk 700, değer sağa yaslı 800. */
@Composable
fun KeyValues(rows: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    val t = LocalSekerBulut.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { (k, v) ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(k, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = t.muted)
                Text(
                    v,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold),
                    color = t.ink,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

// ----------------------------------------------------------------------------------------------- hızlı işlem, modül

/** Ana sayfadaki hızlı işlem (`.qa`): 58'lik renkli kutuda ikon, altında etiket. */
@Composable
fun QuickAction(icon: KI, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color? = null) {
    val t = LocalSekerBulut.current
    val cx = color ?: moduleColor(icon)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.9f else 1f, tween(350, easing = KresEase))
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.graphicsLayer { scaleX = s; scaleY = s }.size(58.dp).cardShadow(shape, t.shadow).background(mix(cx, 0.20f, t.surface), shape),
            contentAlignment = Alignment.Center,
        ) { KIcon(icon, size = 30.dp, color = color) }
        Text(label, style = KresType.quickLabel, color = t.ink, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
    }
}

/** Menüdeki modül kartı (`.mod`): çok soluk modül renginde zemin, 34'lük ikon, altında Baloo 13 ad. */
@Composable
fun ModuleTile(icon: KI, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color? = null, badge: Int = 0) {
    val t = LocalSekerBulut.current
    val cx = color ?: moduleColor(icon)
    val shape = RoundedCornerShape(KresDims.tile)
    Box(modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .cardShadow(shape, t.shadow)
                .clip(shape)
                .background(mix(cx, if (t.dark) 0.08f else 0.05f, t.surface))
                .pressScale(0.94f, onClick)
                .padding(horizontal = 6.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            KIcon(icon, size = 34.dp, color = color)
            Text(label, style = KresType.tileLabel, color = t.ink, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
        }
        if (badge > 0) {
            Text(
                "$badge",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).background(t.danger, Pill).padding(horizontal = 7.dp, vertical = 1.dp),
            )
        }
    }
}

/** Gün seçici kutusu (`.day`): 56×70, gün adı ve sayısı; seçili olan marka renginde. */
@Composable
fun DayChip(name: String, number: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalSekerBulut.current
    val b = LocalBrand.current
    val shape = RoundedCornerShape(KresDims.tile)
    val bg by animateColorAsState(if (selected) b.brand else t.surface, tween(300))
    val fg = if (selected) b.onBrand else t.ink
    Column(
        modifier
            .width(56.dp)
            .heightIn(min = 70.dp)
            .cardShadow(shape, t.shadow)
            .clip(shape)
            .background(bg)
            .selectable(selected, onClick = onClick, role = Role.Tab)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(name, style = KresType.dayName, color = if (selected) fg.copy(alpha = 0.85f) else t.muted)
        Text(number, style = KresType.dayNumber, color = fg)
    }
}

// ----------------------------------------------------------------------------------------------- giriş ve seçimler

/**
 * Giriş alanı (`.fld`): 56 yükseklik, açık zemin, 18 köşe, kayan etiket. Odakta zemin yüzeye döner ve kenarlık
 * marka rengini alır; etiket küçülüp (0.78) yukarı kayar. Hata varsa kenarlık kırmızı, altında hata satırı.
 * [lines] 1'den büyükse çok satırlı (`textarea`, en az 110 yükseklik); [maxLength] verilirse sayaç görünür.
 */
@Composable
fun KField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    icon: KI? = null,
    error: String? = null,
    lines: Int = 1,
    maxLength: Int? = null,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val t = LocalSekerBulut.current
    val b = LocalBrand.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bad = error != null
    val raised = focused || value.isNotEmpty()
    val lift by animateFloatAsState(if (raised) 1f else 0f, tween(250, easing = KresEase))
    val border by animateColorAsState(
        when { bad -> t.danger; focused -> b.brand; else -> Color.Transparent },
        tween(300),
    )
    val bg by animateColorAsState(
        when { bad -> mix(t.danger, 0.07f, t.surface); focused -> t.surface; else -> t.surface2 },
        tween(300),
    )
    val shake = remember { Animatable(0f) }
    LaunchedEffect(error) {
        if (error != null) {
            shake.snapTo(0f)
            shake.animateTo(0f, keyframes { durationMillis = 450; -8f at 90; 7f at 180; -5f at 270; 3f at 360 })
        }
    }
    val multi = lines > 1
    val shape = RoundedCornerShape(KresDims.field)
    Column(modifier.fillMaxWidth().graphicsLayer { translationX = shake.value * density }) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = if (multi) 110.dp else 56.dp)
                .clip(shape)
                .background(bg)
                .border(2.dp, border, shape)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        ) {
            val labelColor = when { bad -> t.danger; raised -> b.ink; else -> t.muted }
            Text(
                label,
                style = KresType.field.copy(fontWeight = if (raised) androidx.compose.ui.text.font.FontWeight.ExtraBold else androidx.compose.ui.text.font.FontWeight.Normal),
                color = labelColor,
                maxLines = 1,
                modifier = Modifier
                    .clearAndSetSemantics {}
                    .padding(start = 17.dp, top = 17.dp)
                    .graphicsLayer {
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                        translationY = -10.dp.toPx() * lift
                        val s = 1f - 0.22f * lift
                        scaleX = s; scaleY = s
                    },
            )
            BasicTextField(
                value = value,
                onValueChange = { v -> onValueChange(if (maxLength != null) v.take(maxLength) else v) },
                enabled = enabled && onClick == null,
                readOnly = readOnly,
                singleLine = !multi,
                minLines = if (multi) 3 else 1,
                textStyle = KresType.field.copy(color = t.ink),
                cursorBrush = SolidColor(b.brand),
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                visualTransformation = visualTransformation,
                interactionSource = interaction,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = if (icon != null || trailing != null) 46.dp else 16.dp, top = if (multi) 28.dp else 24.dp, bottom = if (maxLength != null && multi) 24.dp else 8.dp)
                    .semantics { text = androidx.compose.ui.text.AnnotatedString(label) },
            )
            if (icon != null || trailing != null) {
                Box(Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 12.dp)) {
                    CompositionLocalProvider(LocalContentColor provides if (focused) b.brand else t.muted) {
                        if (trailing != null) trailing() else KIcon(icon!!, size = 24.dp, color = if (focused) b.brand else null)
                    }
                }
            }
            if (maxLength != null) {
                Text(
                    "${value.length}/$maxLength",
                    style = KresType.note.copy(fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp)),
                    color = t.muted,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 8.dp),
                )
            }
        }
        if (error != null) {
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                KIcon(KI.X, size = 16.dp, tint = t.danger)
                Text(error, style = MaterialTheme.typography.bodySmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = t.danger)
            }
        }
    }
}

/** Onay kutusu (`.ck`): 28'lik kutu, 10 köşe; seçilince marka rengine dolar, tik çizilir ve jöle gibi esner. */
@Composable
fun KCheckbox(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    ChoiceRow(label, checked, onCheckedChange, modifier, enabled, round = false)
}

/** Seçenek düğmesi (`.rd`): 28'lik daire; seçilince marka rengi ve ortada beyaz nokta. */
@Composable
fun KRadio(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    ChoiceRow(label, selected, { onClick() }, modifier, enabled, round = true)
}

@Composable
private fun ChoiceRow(label: String, on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier, enabled: Boolean, round: Boolean) {
    val t = LocalSekerBulut.current
    val b = LocalBrand.current
    val jelly = remember { Animatable(1f) }
    var first by remember { androidx.compose.runtime.mutableStateOf(true) }
    LaunchedEffect(on) {
        if (first) { first = false; return@LaunchedEffect }
        if (on && !round) jelly.animateTo(1f, keyframes { durationMillis = 500; 1.25f at 150; 0.85f at 250; 1.08f at 350 })
    }
    val fill by animateColorAsState(if (on) b.brand else t.surface, tween(300))
    val edge by animateColorAsState(if (on) b.brand else t.muted, tween(300))
    val mark by animateFloatAsState(if (on) 1f else 0f, tween(350, easing = KresEase))
    Row(
        modifier
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .toggleable(on, enabled = enabled, role = if (round) Role.RadioButton else Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val shape = if (round) CircleShape else RoundedCornerShape(10.dp)
        Box(
            Modifier.size(28.dp).graphicsLayer { scaleX = jelly.value; scaleY = 2f - jelly.value }.background(fill, shape).border(2.5.dp, edge, shape),
            contentAlignment = Alignment.Center,
        ) {
            if (round) {
                Box(Modifier.size(12.dp).graphicsLayer { scaleX = mark; scaleY = mark }.background(b.onBrand, CircleShape))
            } else if (mark > 0f) {
                Box(Modifier.alpha(mark)) { KIcon(KI.Check, size = 18.dp, tint = b.onBrand) }
            }
        }
        Text(label, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = t.ink)
    }
}

/** Anahtar (`.sw`): solda ad ve isteğe bağlı açıklama, sağda 56×34 iz; açılınca iz marka rengine döner. */
@Composable
fun KSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, subtitle: String? = null, enabled: Boolean = true) {
    val t = LocalSekerBulut.current
    val b = LocalBrand.current
    val x by animateDpAsState(if (checked) 22.dp else 0.dp, tween(450, easing = KresEase))
    val track by animateColorAsState(if (checked) b.brand else t.line, tween(300))
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .alpha(if (enabled) 1f else 0.6f)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = t.ink)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = t.muted)
        }
        Box(Modifier.size(56.dp, 34.dp).background(track, Pill)) {
            Box(
                Modifier.offset(x = 4.dp + x, y = 4.dp).size(26.dp)
                    .boxShadow(CircleShape, Color(0x40000000), blur = 5.dp, offsetY = 2.dp)
                    .background(Color.White, CircleShape),
            )
        }
    }
}

/** Seçenek kutusu (`.opt`): seçim satırını kart gibi çerçeveler; seçiliyken zemin açık marka rengidir. */
@Composable
fun OptionBox(selected: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val t = LocalSekerBulut.current
    val b = LocalBrand.current
    val shape = RoundedCornerShape(KresDims.tile)
    val bg by animateColorAsState(if (selected) b.soft else t.surface, tween(200))
    Box(modifier.fillMaxWidth().cardShadow(shape, t.shadow).clip(shape).background(bg).padding(horizontal = 14.dp, vertical = 4.dp)) {
        content()
    }
}

/** Satır içi metin stili yardımcısı: içeriğe yazı stili ve rengi verir. */
@Composable
fun Styled(style: TextStyle, color: Color, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalContentColor provides color) { ProvideTextStyle(style, content) }
}

/** Ekran gövdesindeki dikey boşluk (`.pad` gap 18). */
@Composable
fun Gap(height: Dp = KresDims.gap) = Spacer(Modifier.height(height))

