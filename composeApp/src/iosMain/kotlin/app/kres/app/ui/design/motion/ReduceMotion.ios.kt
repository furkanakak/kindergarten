package app.kres.app.ui.design.motion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled

/** iOS: Ayarlar › Erişilebilirlik › Hareket › Hareketi Azalt. */
@Composable
internal actual fun rememberPlatformReduceMotion(): Boolean = remember { UIAccessibilityIsReduceMotionEnabled() }

internal actual val platformPullToRefresh: Boolean = true
