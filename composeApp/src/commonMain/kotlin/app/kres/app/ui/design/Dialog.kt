package app.kres.app.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.mix
import app.kres.shared.i18n.AppText

/** Alt sayfa ve ortadaki pencerenin arkasındaki karartma (`.sh-bd`: `rgba(20,16,40,.25)`). Bulanıklık [BackdropHost]'ta. */
internal val ScrimColor = Color(0x40141028)

/**
 * Ortada açılan kısa pencere: onay ve uyarılar için. Seçenek listeleri ve formlar [KSheet] ile alttan açılır.
 * Arkada alt sayfayla aynı bulanıklık ve karartma vardır; dışarı dokununca kapanır. Açılırken hafifçe büyüyerek gelir.
 * Sağ üstte her zaman kapatma düğmesi ([KCloseButton]) durur; sistem geri hareketi ve masaüstünde Esc de [onDismiss] çağırır.
 */
@Composable
fun KDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String? = null,
    icon: KI? = null,
    iconColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var shown by remember { mutableStateOf(visible) }
    val progress = remember { Animatable(if (visible) 1f else 0f) }
    LaunchedEffect(visible) {
        if (visible) {
            shown = true
            progress.animateTo(1f, tween(420, easing = KresEase))
        } else {
            progress.animateTo(0f, tween(200))
            shown = false
        }
    }
    ReportBackdrop { progress.value }
    if (!shown) return
    val t = LocalSekerBulut.current
    SheetWindow(onDismiss) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
                    .background(ScrimColor)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            )
            Box(
                Modifier
                    .padding(28.dp)
                    .widthIn(max = 400.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = progress.value
                        alpha = p.coerceIn(0f, 1f)
                        val s = 0.9f + 0.1f * p
                        scaleX = s; scaleY = s
                    }
                    .boxShadow(RoundedCornerShape(30.dp), Color(0x40000000), blur = 40.dp, offsetY = 16.dp, spread = (-10).dp)
                    .clip(RoundedCornerShape(30.dp))
                    .background(t.surface)
                    // Pencerenin boş yerine dokunmak perdeye geçmez (pencere kapanmaz); yazı alanının odağını bırakır.
                    .clearFocusOnTap(),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 24.dp, bottom = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (icon != null) {
                        val c = iconColor ?: moduleColor(icon)
                        Box(Modifier.size(56.dp).background(mix(c, 0.16f, t.surface), RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                            KIcon(icon, size = 30.dp, color = iconColor, tint = iconColor ?: t.ink)
                        }
                    }
                    if (title != null) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleLarge,
                            color = t.ink,
                            textAlign = TextAlign.Center,
                            // Simge yoksa başlık en üstte, sağdaki kapatma düğmesiyle çakışmasın.
                            modifier = Modifier.padding(horizontal = if (icon == null) 30.dp else 0.dp).semantics { heading() },
                        )
                    }
                    content()
                }
                KCloseButton(onDismiss, Modifier.align(Alignment.TopEnd).padding(4.dp))
            }
        }
    }
}

/**
 * Kısa onay penceresi: başlık, açıklama, iki düğme (onay + vazgeç). [danger] ise onay düğmesi kırmızıdır.
 * Onaylayınca [onConfirm] çağrılır; pencereyi kapatmak çağıranın işidir (ör. istek bitince).
 */
@Composable
fun KConfirmDialog(
    visible: Boolean,
    title: String,
    message: String?,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    danger: Boolean = false,
    icon: KI? = null,
    busy: Boolean = false,
    dismissText: String = AppText.commonVazgec(),
) {
    val t = LocalSekerBulut.current
    KDialog(visible, onDismiss, title = title, icon = icon, iconColor = if (danger) t.danger else null) {
        if (message != null) {
            Text(message, style = MaterialTheme.typography.bodyMedium, color = t.muted, textAlign = TextAlign.Center)
        }
        Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            KButton(confirmText, onConfirm, kind = if (danger) ButtonKind.Danger else ButtonKind.Primary, fill = true, loading = busy)
            KButton(dismissText, onDismiss, kind = ButtonKind.Text, fill = true, enabled = !busy)
        }
    }
}

/** Yan yana iki düğme satırı (pencerelerde kısa seçimler için). */
@Composable
fun DialogButtons(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
}
