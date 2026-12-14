package app.kres.app.ui.design.motion

import androidx.compose.runtime.Composable

/** Masaüstünde ortak bir "hareketi azalt" ayarı yok; hareketler açık. Testler [LocalReduceMotion] ile zorlar. */
@Composable
internal actual fun rememberPlatformReduceMotion(): Boolean = false
