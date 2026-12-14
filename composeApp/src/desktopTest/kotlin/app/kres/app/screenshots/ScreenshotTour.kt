package app.kres.app.screenshots

import app.kres.app.ui.main.MealListRoute
import app.kres.app.ui.main.Tab
import app.kres.app.ui.main.LanguageRoute
import app.kres.app.ui.main.StaffRoute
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
import app.kres.app.ui.main.ChildMedicationsRoute
import app.kres.app.ui.main.ChildVaccinationsRoute
import app.kres.app.ui.main.ConversationRoute
import app.kres.app.ui.main.FeesAdminRoute
import app.kres.app.ui.main.MessagesRoute
import app.kres.app.ui.main.NotificationsRoute
import app.kres.app.ui.main.OwnFeesRoute
import app.kres.app.ui.main.PollsRoute
import app.kres.app.ui.main.PrivacyRoute
import app.kres.app.ui.main.tabsFor
import app.kres.app.ui.messages.titleFor
import io.ktor.client.engine.java.Java
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/**
 * Belgeler için ekran görüntüsü turu: giriş ekranı, her rolün ana sekmeleri, sınıf bölümleri ve "Daha" menüsünden
 * açılan ekranlar; iPhone (390×844), Android (412×915), Mac (1280×800) ve Windows (1366×768) boyutunda.
 * Her görüntünün rolü, cihazı ve ekran adı `tour-manifest.json` dosyasına yazılır (galeri sayfası bunu okur).
 * Alt ekranlar uygulamanın kendi gezinme kanalıyla ([app.kres.app.navigation.AppNavigator]) açılır.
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
    /** Yalnızca bazı boyutlar için (ör. -Pkres.screenshots.devices=iphone,mac); verilmezse hepsi. */
    private val devices: List<Device> = System.getProperty("kres.screenshots.devices")?.takeIf { it.isNotBlank() }
        ?.split(',')?.map { it.trim().lowercase() }
        ?.let { wanted -> Device.entries.filter { d -> wanted.any { d.folder.startsWith(it) } } }
        ?: Device.entries
    private val apiBaseUrl: String = System.getProperty("kres.apiBaseUrl")?.takeIf { it.isNotBlank() } ?: "http://localhost:8080"

    private enum class Device(val folder: String, val width: Int, val height: Int, val density: Float, val phone: Boolean) {
        IPHONE("iphone-390x844", 390, 844, 2f, phone = true),
        ANDROID("android-412x915", 412, 915, 2f, phone = true),
        MAC("mac-1280x800", 1280, 800, 1f, phone = false),
        WINDOWS("windows-1366x768", 1366, 768, 1f, phone = false),
    }

    private data class Entry(val persona: String, val device: String, val name: String, val file: String)

    private val manifest = mutableListOf<Entry>()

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
        // Belgeler açık temayla çekilir (-Pkres.screenshots.theme=dark ile koyu).
        app.kres.app.ui.theme.ForcedDarkTheme = System.getProperty("kres.screenshots.theme") == "dark"
        for (device in devices) {
            captureLogin(dir, device)
            for (persona in personas) capture(dir, device, persona)
        }
        File(dir, "tour-manifest.json").writeText(
            manifest.joinToString(",\n", "[\n", "\n]\n") { e ->
                """ {"persona":"${e.persona}","device":"${e.device}","name":"${e.name}","file":"${e.file}"}"""
            },
        )
    }

    private fun record(device: Device, persona: String, name: String, file: String) {
        manifest += Entry(persona, device.folder, name, "${device.folder}/$file.png")
    }

    /** Oturumsuz açılış: giriş ekranı. */
    private fun captureLogin(root: File, device: Device) = runBlocking(Dispatchers.Main) {
        val config = AppConfig(apiBaseUrl = apiBaseUrl, brandOrganizationId = null, appDisplayName = "Kreş")
        val container = AppContainer(config, PlatformDependencies(Java.create(), InMemoryTokenStore(), deviceLanguage = { "tr" }), this)
        val shot = Shot(device, container, this.coroutineContext)
        shot.settle()
        shot.save(File(root, device.folder).apply { mkdirs() }, "0-giris")
        record(device, "giris", "Giriş", "0-giris")
        shot.close()
        coroutineContext.cancelChildren()
    }

    /** Bir rol için "Daha" menüsünden açılan ekranlar; yalnızca o rolün görebildikleri. */
    private data class SubScreen(val file: String, val name: String, val route: Any)

    private suspend fun subScreens(container: AppContainer, access: Access): List<SubScreen> = buildList {
        if (access.showMessages) {
            add(SubScreen("mesajlar", "Mesajlar", MessagesRoute))
            container.messagesRepository.threads().firstOrNull()?.let { add(SubScreen("konusma", "Mesaj: konuşma", ConversationRoute(it.id, it.titleFor(access)))) }
        }
        add(SubScreen("bildirimler", "Bildirimler", NotificationsRoute))
        if (access.showPolls) add(SubScreen("anketler", "Anketler", PollsRoute))
        if (access.showChildMedications) add(SubScreen("ilac", "İlaç talimatları", ChildMedicationsRoute))
        if (access.showChildVaccinations) add(SubScreen("asi", "Aşı kartı", ChildVaccinationsRoute))
        if (access.showOwnFees) add(SubScreen("aidat", "Aidat", OwnFeesRoute))
        if (access.showFeesAdmin && access.showClassroom) add(SubScreen("aidat-yonetimi", "Aidat yönetimi", FeesAdminRoute))
        if (access.showStaff) add(SubScreen("personel", "Personel", StaffRoute))
        if (access.showMenu) add(SubScreen("yemek-listesi", "Yemek listesi", MealListRoute))
        add(SubScreen("kvkk", "KVKK ve gizlilik", PrivacyRoute))
        add(SubScreen("dil", "Dil seçimi", LanguageRoute))
    }

    private fun capture(root: File, device: Device, persona: Persona) = runBlocking(Dispatchers.Main) {
        val config = AppConfig(apiBaseUrl = apiBaseUrl, brandOrganizationId = null, appDisplayName = "Kreş")
        val tokens = InMemoryTokenStore()
        val container = AppContainer(config, PlatformDependencies(Java.create(), tokens, deviceLanguage = { "tr" }), this)
        tokens.write(container.authRepository.login(persona.email, DEMO_PASSWORD).token)
        val access = Access(container.authRepository.me())
        val tabs = tabsFor(access)
        val shot = Shot(device, container, this.coroutineContext)
        val out = File(root, device.folder).apply { mkdirs() }

        var n = 0
        fun save(file: String, name: String) {
            n += 1
            val fileName = "${persona.file}-${n.toString().padStart(2, '0')}-$file"
            shot.save(out, fileName)
            record(device, persona.file, name, fileName)
        }
        tabs.forEachIndexed { index, tab ->
            if (index > 0) {
                // Dar ekranda alt çubuk, genişte sol ray (bkz. MainShell). Koordinatlar dp cinsinden.
                shot.tap(
                    if (device.phone) Offset((index + 0.5f) * device.width / tabs.size, device.height - 40f)
                    else Offset(40f, 40f + index * 60f),
                )
            }
            shot.settle()
            save(tab.name.lowercase(), tab.title)
            if (tab == Tab.CLASSROOM) {
                // Sınıf bölümleri (Yoklama, Yemek, İlaç, Teslim) sayfanın üstündeki sekmelerdir.
                val sections = access.classroomSections
                val contentLeft = if (device.phone) 0f else RAIL_WIDTH
                val contentWidth = device.width - contentLeft
                val rowWidth = minOf(contentWidth, 720f)
                val rowLeft = contentLeft + (contentWidth - rowWidth) / 2
                val y = TOP_BAR + (if (access.groups.size > 1) CHOICE_ROW else 0f) + DATE_ROW + 26f
                sections.forEachIndexed { i, section ->
                    if (i == 0) return@forEachIndexed
                    shot.tap(Offset(rowLeft + (i + 0.5f) * rowWidth / sections.size, y))
                    shot.settle()
                    save("sinif-${section.name.lowercase()}", "${tab.title}: ${section.title}")
                }
                if (sections.size > 1) {
                    shot.tap(Offset(rowLeft + 0.5f * rowWidth / sections.size, y))
                    shot.settle()
                }
            }
        }
        subScreens(container, access).forEach { sub ->
            container.navigator.open(sub.route)
            shot.settle()
            save(sub.file, sub.name)
        }
        shot.close()
        coroutineContext.cancelChildren()
    }

    /** Bir sahne: uygulamayı belirli boyut ve yoğunlukta çizer, dokunur, PNG kaydeder. */
    private class Shot(private val device: Device, container: AppContainer, context: kotlin.coroutines.CoroutineContext) {
        private val owner = object : LifecycleOwner, ViewModelStoreOwner {
            override val lifecycle = LifecycleRegistry(this).apply { currentState = Lifecycle.State.RESUMED }
            override val viewModelStore = ViewModelStore()
        }
        private val scale = device.density
        private val scene = ImageComposeScene(
            width = (device.width * scale).toInt(),
            height = (device.height * scale).toInt(),
            density = Density(scale),
            coroutineContext = context,
        ) {
            CompositionLocalProvider(LocalLifecycleOwner provides owner, LocalViewModelStoreOwner provides owner) {
                KresApp(container)
            }
        }
        private var nanos = 0L

        suspend fun settle() = repeat(40) {
            delay(100)
            nanos += 100_000_000
            scene.render(nanos)
        }

        fun tap(dp: Offset) {
            val px = Offset(dp.x * scale, dp.y * scale)
            scene.sendPointerEvent(PointerEventType.Press, px)
            scene.sendPointerEvent(PointerEventType.Release, px)
        }

        fun save(dir: File, name: String) {
            // İmleç bir öğenin üstünde kalırsa görüntüde vurgulu çıkar; köşeye çekilir.
            scene.sendPointerEvent(PointerEventType.Move, Offset(1f, 1f))
            nanos += 100_000_000
            val image = scene.render(nanos).encodeToData(EncodedImageFormat.PNG) ?: error("PNG üretilemedi")
            File(dir, "$name.png").writeBytes(image.bytes)
        }

        fun close() = scene.close()
    }

    private companion object {
        /** Yalnızca yerel demo verisinin şifresi (server/.../seed/DemoData.kt). */
        const val DEMO_PASSWORD = "Kres2026!"

        // Sınıf bölüm sekmelerine dokunmak için yaklaşık yerleşim (dp): üst çubuk, sınıf seçimi, tarih satırı, sol ray.
        const val TOP_BAR = 146f
        const val CHOICE_ROW = 56f
        const val DATE_ROW = 58f
        const val RAIL_WIDTH = 100f
    }
}
