package app.kres.app.screenshots

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import app.kres.app.AppContainer
import app.kres.app.KresApp
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.ui.main.tabsFor
import io.ktor.client.engine.java.Java
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/**
 * Belgeler için ekran görüntüsü turu: her rolün ana sekmeleri, telefon (390×844) ve masaüstü (1280×800) boyutunda.
 *
 * Normal test çalıştırmasında hiçbir şey yapmaz. Yerel sunucu (demo verisiyle) açıkken şöyle çalıştırılır:
 * ```
 * .\gradlew.bat :composeApp:desktopTest --tests "*ScreenshotTour*" -Pkres.screenshots.dir=docs/screenshots
 * ```
 * Görüntüler Compose Desktop (Skia) ile çizilir: düzen ve içerik uygulamanınkiyle aynıdır, ama yazı tipi,
 * sistem çubukları ve kaydırma davranışı gerçek iOS / macOS ile birebir değildir.
 */
@OptIn(ExperimentalComposeUiApi::class)
class ScreenshotTour {
    private val outDir: File? = System.getProperty("kres.screenshots.dir")?.takeIf { it.isNotBlank() }?.let(::File)
    private val apiBaseUrl: String = System.getProperty("kres.apiBaseUrl")?.takeIf { it.isNotBlank() } ?: "http://localhost:8080"

    private enum class Device(val folder: String, val width: Int, val height: Int, val density: Float) {
        PHONE("iphone-390x844", 390, 844, 2f),
        DESKTOP("mac-1280x800", 1280, 800, 1f),
    }

    private data class Persona(val file: String, val email: String)

    private val personas = listOf(
        Persona("veli", "veli@papatya.test"),
        Persona("ogretmen", "elif@papatya.test"),
        Persona("yonetici", "mudur@papatya.test"),
        Persona("muhasebe", "muhasebe@papatya.test"),
        Persona("servis", "servis@papatya.test"),
    )

    @Test
    fun captureMainScreens() {
        val dir = outDir ?: return // Belge üretimi istenmedi.
        for (device in Device.entries) for (persona in personas) capture(dir, device, persona)
    }

    private fun capture(root: File, device: Device, persona: Persona) = runBlocking(Dispatchers.Main) {
        val config = AppConfig(apiBaseUrl = apiBaseUrl, brandOrganizationId = null, appDisplayName = "Kreş")
        val tokens = InMemoryTokenStore()
        val container = AppContainer(config, PlatformDependencies(Java.create(), tokens), this)
        tokens.write(container.authRepository.login(persona.email, DEMO_PASSWORD).token)
        val tabs = tabsFor(Access(container.authRepository.me()))

        val owner = object : LifecycleOwner, ViewModelStoreOwner {
            override val lifecycle = LifecycleRegistry(this).apply { currentState = Lifecycle.State.RESUMED }
            override val viewModelStore = ViewModelStore()
        }
        val scale = device.density
        val scene = ImageComposeScene(
            width = (device.width * scale).toInt(),
            height = (device.height * scale).toInt(),
            density = Density(scale),
            coroutineContext = coroutineContext,
        ) {
            CompositionLocalProvider(LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                KresApp(container)
            }
        }
        var nanos = 0L
        suspend fun settle() = repeat(40) {
            delay(100)
            nanos += 100_000_000
            scene.render(nanos)
        }

        val out = File(root, device.folder).apply { mkdirs() }
        tabs.forEachIndexed { index, tab ->
            if (index > 0) {
                // Dar ekranda alt çubuk, genişte sol ray (bkz. MainShell). Koordinatlar dp cinsinden.
                val point = when (device) {
                    Device.PHONE -> Offset((index + 0.5f) * device.width / tabs.size, device.height - 40f)
                    Device.DESKTOP -> Offset(40f, 40f + index * 60f)
                }
                val px = Offset(point.x * scale, point.y * scale)
                scene.sendPointerEvent(PointerEventType.Press, px)
                scene.sendPointerEvent(PointerEventType.Release, px)
            }
            settle()
            val image = scene.render(nanos).encodeToData(EncodedImageFormat.PNG) ?: error("PNG üretilemedi")
            File(out, "${persona.file}-${index + 1}-${tab.name.lowercase()}.png").writeBytes(image.bytes)
        }
        scene.close()
        coroutineContext.cancelChildren()
    }

    private companion object {
        /** Yalnızca yerel demo verisinin şifresi (server/.../seed/DemoData.kt). */
        const val DEMO_PASSWORD = "Kres2026!"
    }
}
