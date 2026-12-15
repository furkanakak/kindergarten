package app.kres.app.ui.theme

import androidx.compose.runtime.Composable

/**
 * Durum ve gezinme çubuğu simgelerinin rengi uygulamanın seçili temasına uyar (sistemin temasına değil): koyu temada
 * açık simgeler, açık temada koyu simgeler. Tema ayarı değişince hemen uygulanır.
 */
@Composable
internal expect fun SystemBarAppearance(dark: Boolean, followSystem: Boolean)
