package app.kres.app.ui.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import app.kres.app.data.repository.PickedFile

/*
 * Platforma özgü iki parça. `expect` burada ortak kodda "böyle bir fonksiyon var" der;
 * her platform kendi `actual` uygulamasını verir:
 *
 *   androidMain/.../PlatformMedia.android.kt   → Media3 ExoPlayer, sistem fotoğraf seçicisi
 *   desktopMain/.../PlatformMedia.desktop.kt   → JavaFX MediaPlayer, dosya seçme penceresi
 *   iosMain/.../PlatformMedia.ios.kt           → AVPlayerViewController, PHPickerViewController
 */

/** Uygulama içi video oynatıcı. Oynat / duraklat denetimleri platformun kendi denetimleridir. */
@Composable
expect fun VideoPlayer(url: String, modifier: Modifier = Modifier)

/** Fotoğraf ve video seçme penceresini açar (birden fazla seçilebilir). */
fun interface MediaPickerLauncher {
    fun launch()
}

/**
 * Seçiciyi hazırlar. Kullanıcı bir ya da birden fazla fotoğraf / video seçince [onPicked] seçim sırasıyla, ana iş
 * parçacığında bir kez çağrılır; vazgeçerse hiçbir şey çağrılmaz, bir dosya okunamazsa [onError] çağrılır (okunanlar
 * yine eklenir).
 */
@Composable
expect fun rememberMediaPicker(onPicked: (List<PickedFile>) -> Unit, onError: (String) -> Unit): MediaPickerLauncher

/**
 * Testlerde platform seçicisinin yerine geçer: verilirse pencere açılmaz, dönen dosyalar seçilmiş sayılır.
 * Uygulamada hiç verilmez.
 */
val LocalPickedFilesOverride = staticCompositionLocalOf<(() -> List<PickedFile>)?> { null }

/** Bir seferde seçilebilecek en çok dosya (sunucunun gönderi sınırı). */
const val MAX_PICK = app.kres.shared.model.UploadRules.MAX_ITEMS

/** Dosya uzantısından içerik türü (sunucunun kabul ettiği türler; bkz. server StorageKeys). */
fun contentTypeForFileName(name: String): String? = when (name.substringAfterLast('.', "").lowercase()) {
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "webp" -> "image/webp"
    "heic" -> "image/heic"
    "mp4", "m4v" -> "video/mp4"
    "mov" -> "video/quicktime"
    "webm" -> "video/webm"
    else -> null
}
