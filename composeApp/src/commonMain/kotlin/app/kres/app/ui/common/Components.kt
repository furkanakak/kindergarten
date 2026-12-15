package app.kres.app.ui.common

import androidx.compose.foundation.layout.offset
import app.kres.app.ui.design.motion.DriftingCloud
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.CloudPage
import app.kres.app.ui.design.FilterChip
import app.kres.app.ui.design.Illustration
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KLink
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.LocalBottomBarInset
import app.kres.app.ui.design.Loader
import app.kres.app.ui.design.NavFab
import app.kres.app.ui.design.StateMessage
import app.kres.app.ui.design.ToastState
import app.kres.app.ui.design.TopBarButton
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.mix
import app.kres.shared.i18n.AppText
import coil3.compose.AsyncImage
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/**
 * Sekme kökünde büyük başlığın altına eklenen ortak içerik (çocuk / kurum seçici, bekleyen davetler). [MainShell]
 * verir; alt sayfalarda yoktur.
 */
val LocalPageHeaderExtra = androidx.compose.runtime.staticCompositionLocalOf<(@Composable () -> Unit)?> { null }

/**
 * Her ekranın iskeleti (Şeker Bulut `.hd` + `.tb`): bulutlu büyük başlık içerikle kayar, küçük başlık çubuğu
 * yaylanarak iner. Başlık zemini [headerColor] (ekranın modül rengi) ile açılır; [subtitle] başlığın üstündeki
 * küçük satır, [header] başlığın altındaki ek içerik (ör. çip satırı).
 *
 * [message] gösterilecek tek seferlik bildirimdir (ör. "Kaydedildi"); üstten inen bildirim olarak görünür,
 * ardından [onMessageShown] çağrılır ve ViewModel mesajı temizler.
 *
 * [floatingActionButton] verilirse sağ altta yuvarlak marka düğmesi olarak, alt menünün üstünde, hızlı işlem düğmesinin
 * yerinde durur; o ekranda hızlı işlem düğmesi gösterilmez (aynı ekranda iki yuvarlak düğme olmaz).
 */
@Composable
fun Page(
    title: String,
    onBack: (() -> Unit)? = null,
    message: String? = null,
    onMessageShown: () -> Unit = {},
    subtitle: String? = null,
    headerColor: Color? = null,
    header: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val toast = remember { ToastState() }
    val bottomInset = LocalBottomBarInset.current
    val extra = LocalPageHeaderExtra.current
    val fullHeader: (@Composable () -> Unit)? = if (extra == null && header == null) null else {
        {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                header?.invoke()
                extra?.invoke()
            }
        }
    }
    LaunchedEffect(message) {
        if (message != null) {
            toast.show(message)
            onMessageShown()
        }
    }
    // Sayfanın kendi düğmesi alt menünün hızlı işlem düğmesinin yerine geçer (o düğme bu ekranda gizlenir, bkz. [ClaimAddAction]).
    val fabBottom = if (bottomInset > 0.dp) bottomInset else 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    CloudPage(
        title = title,
        subtitle = subtitle,
        headerColor = headerColor,
        onBack = onBack,
        backLabel = AppText.commonGeri(),
        actions = actions,
        header = fullHeader,
        toast = toast,
        overlay = {
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = fabBottom)) { floatingActionButton() }
        },
    ) { inner ->
        // Sekme köklerinde alttaki yüzen menü ve onun üstündeki "+" düğmesi içeriğin üstünde durur: içerik ikisinin de
        // üstüne kadar kayabilsin diye düğme payı (54 düğme + 10 boşluk) da eklenir; son satır her zaman tam görünür.
        val contentBottom = if (bottomInset > 0.dp) bottomInset + NavFabClearance else bottomInset
        content(PaddingValues(top = inner.calculateTopPadding(), bottom = contentBottom))
    }
}

/** Alt menünün "+" düğmesinin menü çubuğunun üstünde kapladığı yükseklik (düğme 54 + boşluk). */
internal val NavFabClearance = 64.dp

/**
 * Sayfanın kendi "ekle" düğmesi: alt menünün düğmesiyle aynı görünüm. Göründüğü sürece kabuğun hızlı işlem düğmesi
 * gizlenir. Geniş ekranda sekme kökündeyse düğme sayfada çizilmez, sol menünün düğmesi aynı işi yapar.
 */
@Composable
fun PageFab(label: String, onClick: () -> Unit, icon: KI = KI.Plus) {
    val click by rememberUpdatedState(onClick)
    val action = remember(label, icon) { PageAction(label, icon) { click() } }
    ClaimAddAction(action = action)
    if (!LocalFabInRail.current) NavFab(open = false, onClick = action.onClick, label = label, icon = icon)
}

/** Başlık çubuğundaki ikon düğmesi (`.tb-b`). */
@Composable
fun BarAction(icon: KI, label: String, onClick: () -> Unit, dot: Boolean = false) = TopBarButton(icon, label, onClick, dot)

/** [LoadState]'in üç hâlini aynı biçimde gösterir. */
@Composable
fun <T> LoadStateView(
    state: LoadState<T>,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    when (state) {
        LoadState.Loading -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { Loader(AppText.feedYukleniyor()) }
        is LoadState.Failed -> ErrorState(state.message, onRetry, modifier)
        is LoadState.Ready -> content(state.value)
    }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(KresDims.screen), contentAlignment = Alignment.TopCenter) {
        StateMessage(Illustration.Error, AppText.designBirSorunOldu(), message) {
            KButton(AppText.commonTekrarDene(), onRetry, icon = null)
        }
    }
}

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    // Boş ekran ölü görünmesin: çizimin sağ üstünde küçük bir bulut yavaşça süzülür (hareket azaltılmışsa durur).
    Box(modifier.fillMaxWidth()) {
        StateMessage(Illustration.Empty, text)
        DriftingCloud(Modifier.align(Alignment.TopCenter).offset(x = 70.dp, y = 6.dp), width = 52.dp)
    }
}

/** Başlıklı kart (`.card` + `h2`). Ekranlar içeriği bu kartlarla bölümlere ayırır. */
@Composable
fun SectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    Card(modifier.fillMaxWidth()) {
        if (title != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = LocalSekerBulut.current.ink,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                trailing()
            }
        }
        content()
    }
}

/** Renkli küçük durum etiketi (`.badge`): "Geldi", "Gecikmiş" gibi; zemin rengin %16'sı, yazı koyusu. */
@Composable
fun StatusPill(text: String, color: Color, modifier: Modifier = Modifier) {
    val t = LocalSekerBulut.current
    Text(
        text,
        color = mix(color, if (t.dark) 0.55f else 0.72f, if (t.dark) Color.White else Color.Black),
        style = MaterialTheme.typography.labelSmall,
        modifier = modifier
            .clip(CircleShape)
            .background(mix(color, 0.16f, t.surface))
            .padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** Yatay kaydırılabilir tekli seçim: çocuk, sınıf, bölüm seçimi. */
@Composable
fun <T> ChoiceRow(
    items: List<T>,
    selected: T?,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEach { item ->
            FilterChip(
                selected = item == selected,
                onClick = { onSelect(item) },
                label = { Text(label(item)) },
            )
        }
    }
}

/** "‹ 14 Aralık Pazartesi ›" gün değiştirici. Gelecek günlere geçilemez (isteğe bağlı). */
@Composable
fun DateSwitcher(
    date: LocalDate,
    today: LocalDate,
    onChange: (LocalDate) -> Unit,
    allowFuture: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val t = LocalSekerBulut.current
        KButton(null, { onChange(date.minus(DatePeriod(days = 1))) }, kind = ButtonKind.Neutral, icon = KI.Larr, small = true, contentDescription = AppText.commonOncekiGun())
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (date == today) AppText.commonBugun() else Format.dayName(date.dayOfWeek),
                style = KresType.link,
                color = LocalBrand.current.ink,
            )
            Text(Format.date(date), style = MaterialTheme.typography.titleSmall, color = t.ink)
        }
        if (date != today) {
            KLink(AppText.commonBugun(), { onChange(today) }, Modifier.padding(end = 8.dp))
        }
        KButton(
            null,
            { onChange(date.plus(DatePeriod(days = 1))) },
            kind = ButtonKind.Neutral,
            icon = KI.Rarr,
            small = true,
            enabled = allowFuture || date < today,
            contentDescription = AppText.commonSonrakiGun(),
        )
    }
}

/** Yuvarlak çocuk fotoğrafı; fotoğraf yoksa baş harfler. */
@Composable
fun Avatar(name: String, photoUrl: String?, size: Int = 40) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(LocalBrand.current.soft),
        contentAlignment = Alignment.Center,
    ) {
        // Baş harfler her zaman altta: fotoğraf yüklenirken ya da yüklenemezse boş daire görünmez.
        Text(
            name.split(' ').mapNotNull { it.firstOrNull()?.uppercase() }.take(2).joinToString(""),
            style = KresType.avatar(size),
            color = LocalBrand.current.ink,
        )
        if (photoUrl != null) {
            AsyncImage(
                model = photoUrl,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Etiket + değer satırı ("Kahvaltı · Hepsini yedi"). */
@Composable
fun LabeledValue(label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = LocalSekerBulut.current.muted, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold), color = LocalSekerBulut.current.ink)
    }
}

/** Ekran içeriği için standart dış boşluk. */
val ContentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 40.dp)

/**
 * Gerekçe isteyen onay (kayıt iptali), alt sayfa olarak. Gerekçe boşken onay düğmesi kapalıdır; sunucu da boş
 * gerekçeyi reddeder.
 */
@Composable
fun ReasonDialog(title: String, text: String, label: String, confirm: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var reason by remember { mutableStateOf("") }
    KSheet(visible = true, onDismiss = onDismiss, title = title) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = LocalSekerBulut.current.muted)
        KField(value = reason, onValueChange = { reason = it.take(300) }, label = label, lines = 3, maxLength = 300)
        KButton(confirm, { onConfirm(reason.trim()) }, kind = ButtonKind.Danger, enabled = reason.isNotBlank(), fill = true)
        KButton(AppText.commonVazgec(), onDismiss, kind = ButtonKind.Neutral, fill = true)
    }
}

/** Geri alınamayan bir işlemden (silme) önce sorulan onay, alt sayfa olarak. */
@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    // Kısa onaylar ortada açılır (alt sayfa seçenek listeleri ve formlar içindir).
    app.kres.app.ui.design.KConfirmDialog(
        visible = true, title = title, message = text, confirmText = confirm,
        onConfirm = onConfirm, onDismiss = onDismiss, danger = true, icon = KI.Trash,
    )
}
