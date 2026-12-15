package app.kres.app.ui.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitViewController
import app.kres.app.data.repository.PickedFile
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVKit.AVPlayerViewController
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.UniformTypeIdentifiers.UTTypeMovie
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.memcpy

/** iOS video oynatıcı: sistemin AVPlayerViewController'ı (tam ekran, AirPlay, ses denetimi dahil). */
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun VideoPlayer(url: String, modifier: Modifier) {
    val player = remember(url) { NSURL.URLWithString(url)?.let { AVPlayer(uRL = it) } }
    val controller = remember { AVPlayerViewController() }
    DisposableEffect(player) {
        controller.player = player
        player?.play()
        onDispose { player?.pause() }
    }
    UIKitViewController(factory = { controller }, modifier = modifier)
}

@Composable
actual fun rememberMediaPicker(onPicked: (List<PickedFile>) -> Unit, onError: (String) -> Unit): MediaPickerLauncher {
    val currentOnPicked by rememberUpdatedState(onPicked)
    val currentOnError by rememberUpdatedState(onError)
    // Temsilci (delegate) nesnesi seçici açıkken yaşamalı; remember ile ekran boyunca tutulur.
    val delegate = remember { PickerDelegate(onPicked = { currentOnPicked(it) }, onError = { currentOnError(it) }) }
    return remember {
        MediaPickerLauncher {
            val configuration = PHPickerConfiguration().apply {
                selectionLimit = MAX_PICK.toLong()
                filter = PHPickerFilter.anyFilterMatchingSubfilters(listOf(PHPickerFilter.imagesFilter, PHPickerFilter.videosFilter))
            }
            val picker = PHPickerViewController(configuration).apply { this.delegate = delegate }
            UIApplication.sharedApplication.keyWindow?.rootViewController?.presentViewController(picker, animated = true, completion = null)
        }
    }
}

/**
 * Sistem fotoğraf seçicisinin sonucu. Fotoğraflar sunucuya JPEG olarak gönderilir (HEIC her platformda
 * gösterilemediği için); videolar QuickTime (.mov) olarak gider.
 */
@OptIn(ExperimentalForeignApi::class)
private class PickerDelegate(
    private val onPicked: (List<PickedFile>) -> Unit,
    private val onError: (String) -> Unit,
) : NSObject(), PHPickerViewControllerDelegateProtocol {

    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, completion = null)
        val providers = didFinishPicking.mapNotNull { (it as? PHPickerResult)?.itemProvider }
        if (providers.isEmpty()) return // vazgeçildi
        // Her dosya ayrı yüklenir; hepsi bitince seçim sırasıyla tek seferde verilir (sonuçlar ana kuyrukta toplanır).
        val results = arrayOfNulls<PickedFile>(providers.size)
        var remaining = providers.size
        var failed = false
        providers.forEachIndexed { index, provider ->
            val isVideo = provider.hasItemConformingToTypeIdentifier(UTTypeMovie.identifier)
            val typeId = if (isVideo) UTTypeMovie.identifier else UTTypeImage.identifier
            provider.loadDataRepresentationForTypeIdentifier(typeId) { data, _ ->
                val file = data?.let { if (isVideo) PickedFile("video-${index + 1}.mov", "video/quicktime", it.toByteArray()) else it.asJpeg(index) }
                dispatch_async(dispatch_get_main_queue()) {
                    if (file == null) failed = true else results[index] = file
                    remaining -= 1
                    if (remaining == 0) {
                        if (failed) onError("Dosya okunamadı")
                        val picked = results.filterNotNull()
                        if (picked.isNotEmpty()) onPicked(picked)
                    }
                }
            }
        }
    }

    private fun NSData.asJpeg(index: Int): PickedFile? {
        val jpeg = UIImage.imageWithData(this)?.let { UIImageJPEGRepresentation(it, 0.85) } ?: return null
        return PickedFile("foto-${index + 1}.jpg", "image/jpeg", jpeg.toByteArray())
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    if (size == 0) return ByteArray(0)
    return ByteArray(size).apply { usePinned { memcpy(it.addressOf(0), bytes, length) } }
}
