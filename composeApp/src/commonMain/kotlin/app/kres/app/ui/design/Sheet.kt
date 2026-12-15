package app.kres.app.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kres.app.ui.theme.LocalSekerBulut
import kotlinx.coroutines.launch

/**
 * Şeker Bulut alt sayfası (`#sheet`): ekranın altından 10'luk boşlukla yüzen, 34 köşeli yüzey panel; arkada bulanık
 * koyu perde, üstte tutamak. Aşağı 110'dan fazla sürüklenince ya da perdeye dokununca kapanır.
 * [visible] false olunca kayarak çıkar, sonra kaldırılır.
 * Başlık satırının sağında her zaman kapatma düğmesi ([KCloseButton]) durur; sistem geri hareketi ve masaüstünde Esc de
 * [onDismiss] çağırır. Uygulamada alt sayfa ve pencere yalnız [KSheet] / [KDialog] ile açılır (bkz. RawDialogUsageTest).
 */
@Composable
fun KSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var shown by remember { mutableStateOf(visible) }
    val progress = remember { Animatable(if (visible) 1f else 0f) }
    LaunchedEffect(visible) {
        if (visible) {
            shown = true
            progress.animateTo(1f, tween(550, easing = KresEase))
        } else {
            progress.animateTo(0f, tween(300))
            shown = false
        }
    }
    // Arkadaki ekran alt sayfa açıldıkça bulanıklaşır (`.sh-bd` backdrop-filter).
    ReportBackdrop { progress.value }
    if (!shown) return
    val t = LocalSekerBulut.current
    val scope = rememberCoroutineScope()
    val drag = remember { Animatable(0f) }
    var panelHeight by remember { mutableStateOf(1) }
    SheetWindow(onDismiss) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
                    .background(ScrimColor)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            )
            // Klavye açılınca sayfa onun üstüne çıkar; yoksa sayfadaki alanlar klavyenin altında kalır.
            val bottom = WindowInsets.navigationBars.union(WindowInsets.ime).asPaddingValues().calculateBottomPadding()
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, bottom = 10.dp + bottom)
                    .heightIn(max = 720.dp)
                    .onSizeChanged { panelHeight = it.height }
                    .graphicsLayer { translationY = (1f - progress.value) * (panelHeight + 40f) + drag.value }
                    .boxShadow(RoundedCornerShape(34.dp), Color(0x59000000), blur = 40.dp, offsetY = 20.dp, spread = (-10).dp)
                    .clip(RoundedCornerShape(34.dp))
                    .background(t.surface)
                    // Panelin boş yerine dokunmak perdeye geçmez (sayfa kapanmaz); yazı alanının odağını bırakır.
                    .clearFocusOnTap(),
            ) {
                // Tutamak: 30 yüksek alan, ortada 44×5 çizgi. Aşağı sürüklenebilir.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    scope.launch {
                                        if (drag.value > 110.dp.toPx()) onDismiss() else drag.animateTo(0f, tween(300, easing = KresEase))
                                    }
                                },
                                onVerticalDrag = { _, dy -> scope.launch { drag.snapTo((drag.value + dy).coerceAtLeast(0f)) } },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(44.dp, 5.dp).clip(RoundedCornerShape(99.dp)).background(t.line))
                }
                // Başlık satırı kaymaz: sağında her zaman kapatma düğmesi durur.
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (title != null) {
                        Text(
                            title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = t.ink,
                            modifier = Modifier.weight(1f).semantics { heading() },
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    KCloseButton(onDismiss)
                }
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    content()
                }
            }
        }
    }
    LaunchedEffect(visible) { if (visible) drag.snapTo(0f) }
}

/**
 * Alt sayfanın penceresi. Karartma tüm ekranı (durum çubuğu ve hareket çubuğu dahil) kaplamalı;
 * Android'de `Popup` sistem çubuklarının içinde kaldığı için orada kenardan kenara bir diyalog kullanılır.
 */
@Composable
internal expect fun SheetWindow(onDismiss: () -> Unit, content: @Composable () -> Unit)
