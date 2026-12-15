package app.kres.app.ui.media

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.kres.app.data.repository.PickedFile
import javafx.application.Platform
import javafx.embed.swing.JFXPanel
import javafx.scene.Scene
import javafx.scene.layout.StackPane
import javafx.scene.media.Media
import javafx.scene.media.MediaPlayer
import javafx.scene.media.MediaView
import java.awt.FileDialog
import java.awt.Frame

/**
 * Masaüstü video oynatıcı: JavaFX MediaPlayer, Swing üzerinden Compose'a gömülür.
 * JavaFX MP4 (H.264/AAC) oynatır; .mov (HEVC) ve .webm desteklenmez, o durumda hata mesajı gösterilir.
 */
@Composable
actual fun VideoPlayer(url: String, modifier: Modifier) {
    val panel = remember { JFXPanel() } // oluşturulması JavaFX çalışma ortamını da başlatır
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(url) {
        Platform.setImplicitExit(false) // oynatıcı ekranı kapanınca JavaFX kapanmasın; tekrar açılabilsin
        var created: MediaPlayer? = null
        Platform.runLater {
            runCatching {
                val mediaPlayer = MediaPlayer(Media(url))
                created = mediaPlayer
                val view = MediaView(mediaPlayer).apply { isPreserveRatio = true }
                val root = StackPane(view).apply { style = "-fx-background-color: black;" }
                view.fitWidthProperty().bind(root.widthProperty())
                view.fitHeightProperty().bind(root.heightProperty())
                panel.scene = Scene(root)
                mediaPlayer.setOnPlaying { playing = true }
                mediaPlayer.setOnPaused { playing = false }
                mediaPlayer.setOnEndOfMedia {
                    mediaPlayer.pause()
                    mediaPlayer.seek(javafx.util.Duration.ZERO)
                }
                mediaPlayer.setOnError { error = "Bu video masaüstünde oynatılamıyor" }
                mediaPlayer.isAutoPlay = true
                player = mediaPlayer
            }.onFailure { error = "Bu video masaüstünde oynatılamıyor" }
        }
        onDispose { Platform.runLater { created?.dispose() } }
    }

    Column(modifier) {
        SwingPanel(background = Color.Black, factory = { panel }, modifier = Modifier.weight(1f).fillMaxWidth())
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = { Platform.runLater { player?.let { if (playing) it.pause() else it.play() } } },
                enabled = player != null && error == null,
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text(if (playing) "Duraklat" else "Oynat", color = Color.White)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
actual fun rememberMediaPicker(onPicked: (List<PickedFile>) -> Unit, onError: (String) -> Unit): MediaPickerLauncher {
    val currentOnPicked by rememberUpdatedState(onPicked)
    val currentOnError by rememberUpdatedState(onError)
    return remember {
        MediaPickerLauncher {
            // FileDialog işletim sisteminin kendi dosya seçme penceresidir; kapanana kadar bekler. Çoklu seçim açık.
            val dialog = FileDialog(null as Frame?, "Fotoğraf ve video seçin", FileDialog.LOAD).apply {
                isMultipleMode = true
                setFilenameFilter { _, name -> contentTypeForFileName(name) != null }
                isVisible = true
            }
            val chosen = dialog.files.orEmpty().toList()
            if (chosen.isEmpty()) return@MediaPickerLauncher // vazgeçildi
            val files = chosen.take(MAX_PICK).map { file ->
                val type = contentTypeForFileName(file.name) ?: return@map null
                runCatching { PickedFile(file.name, type, file.readBytes()) }.getOrNull()
            }
            val read = files.filterNotNull()
            if (read.size < files.size) currentOnError("Bazı dosyalar okunamadı ya da desteklenmiyor")
            if (read.isNotEmpty()) currentOnPicked(read)
        }
    }
}
