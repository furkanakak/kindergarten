package app.kres.app.uitest

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.repository.PickedFile
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.ui.feed.FeedScreen
import app.kres.app.ui.main.MainShell
import app.kres.app.ui.media.LocalPickedFilesOverride
import app.kres.shared.i18n.AppText
import app.kres.shared.model.CreatePostRequest
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.GroupDto
import app.kres.shared.model.MediaDto
import app.kres.shared.model.MediaKind
import app.kres.shared.model.PostDto
import app.kres.shared.model.PostUploadTicket
import app.kres.shared.model.UploadTicket
import app.kres.shared.model.Role as UserRole
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.Clock
import kotlinx.serialization.json.Json
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * "Gönderi" sekmesi ve yeni gönderi formu: sekmenin adı "Gönderi"; formda kişi etiketleme ("Kimler var?") yok,
 * kitle sınıf çipleri ve "Tüm okul"; birden fazla fotoğraf ve video seçilir, sırası korunur, tek tek kaldırılır;
 * paylaşınca hepsi aynı gönderide sırasıyla yüklenir.
 */
@OptIn(ExperimentalTestApi::class)
class PostComposerUiTest {
    private val scope = CoroutineScope(SupervisorJob())
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val now = Clock.System.now()

    @AfterTest
    fun tearDown() = scope.cancel()

    private val groups = listOf(
        GroupDto(id = "g1", name = "Papatyalar", participantCount = 2),
        GroupDto(id = "g2", name = "Gelincikler", participantCount = 2),
        GroupDto(id = "g3", name = "Laleler", participantCount = 2),
    )
    private val admin = Access(Fixtures.me(UserRole.ADMIN).copy(groups = groups))

    /** Sunucuya giden gönderi istekleri ve yüklenen dosyaların boyutları (sırasıyla). */
    private val created = CopyOnWriteArrayList<CreatePostRequest>()
    private val uploads = CopyOnWriteArrayList<String>()

    private fun container(): AppContainer {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            val body: String? = when {
                path == "/api/posts" && request.method == HttpMethod.Post -> {
                    val req = json.decodeFromString(CreatePostRequest.serializer(), (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString())
                    created += req
                    json.encodeToString(
                        PostUploadTicket.serializer(),
                        PostUploadTicket("post1", req.items.indices.map { UploadTicket("m$it", "http://test/upload/$it", "PUT", emptyMap(), now) }),
                    )
                }
                path.startsWith("/upload/") -> {
                    uploads += "${path.substringAfterLast('/')}:${(request.body as OutgoingContent.ByteArrayContent).bytes().size}"
                    ""
                }
                path == "/api/posts/post1/complete" -> json.encodeToString(
                    PostDto.serializer(),
                    PostDto(
                        "post1", "Bahçe", now, "Test Kullanıcı", groupIds = listOf("g1", "g3"), groupNames = listOf("Laleler", "Papatyalar"),
                        media = listOf(MediaDto(id = "m0", kind = MediaKind.PHOTO, url = "http://test/none.jpg", contentType = "image/jpeg", createdAt = now, uploadedByName = "Test")),
                    ),
                )
                path == "/api/posts" || path == "/api/media" -> """{"items":[]}"""
                path.startsWith("/api/groups/") && path.endsWith("/participants") -> "[]"
                path.startsWith("/api/") -> "[]"
                else -> null
            }
            if (body != null) respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            else respond(
                json.encodeToString(ErrorResponse.serializer(), ErrorResponse("not_found", "Bulunamadı")),
                HttpStatusCode.NotFound,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val config = AppConfig(apiBaseUrl = "http://test", brandOrganizationId = null, appDisplayName = "Kreş")
        return AppContainer(config, PlatformDependencies(engine, InMemoryTokenStore(), deviceLanguage = { "tr" }), scope)
    }

    private val anyFab = SemanticsMatcher("yuvarlak düğme") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("fab-") == true }

    private val tags = mapOf(AppText.feedTumOkul() to "all", "Papatyalar" to "g1", "Gelincikler" to "g2", "Laleler" to "g3")

    /** Formdaki kitle çipi (sayfadaki süzgeç çipleriyle karışmasın diye etiketiyle bulunur). */
    private fun DesktopComposeUiTest.chip(text: String) = onNodeWithTag("audience-${tags.getValue(text)}")

    private fun DesktopComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun tabIsNamedGonderi() {
        var failure: Throwable? = null
        // Sekme değiştirmek ve kabuğu kurmak ana (Swing) iş parçacığında olmalı.
        javax.swing.SwingUtilities.invokeAndWait {
            failure = runCatching {
                runDesktopComposeUiTest(400, 860) {
                    val c = container()
                    setContent { TestHost { MainShell(c, admin) } }
                    waitForIdle()
                    onNode(hasContentDescription("Gönderi") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).assertExists()
                    assertEquals(0, onAllNodes(hasText("Akış")).fetchSemanticsNodes().size)
                    assertEquals(0, onAllNodes(hasContentDescription("Akış")).fetchSemanticsNodes().size)
                }
            }.exceptionOrNull()
        }
        failure?.let { throw it }
    }

    @Test
    fun composerPicksManyFilesAndClassChips() = runDesktopComposeUiTest(400, 1400) {
        val c = container()
        val picks = ArrayDeque(
            listOf(
                listOf(
                    PickedFile("bahce1.jpg", "image/jpeg", ByteArray(10)),
                    PickedFile("dans.mp4", "video/mp4", ByteArray(20)),
                    PickedFile("bahce2.png", "image/png", ByteArray(30)),
                ),
                listOf(PickedFile("sarki.mov", "video/quicktime", ByteArray(40))),
            ),
        )
        setContent {
            CompositionLocalProvider(LocalPickedFilesOverride provides { picks.removeFirst() }) {
                TestHost { FeedScreen(c, admin, onOpenMedia = {}) }
            }
        }
        waitForIdle()
        onNode(anyFab).performClick()
        waitForIdle()

        // Kişi etiketleme yok; kitle çipleri: tüm okul ve her sınıf.
        onNode(hasText(AppText.feedKimlerVar())).assertDoesNotExist()
        onNode(hasText(AppText.feedKimeGidecek())).assertExists()
        listOf(AppText.feedTumOkul(), "Papatyalar", "Gelincikler", "Laleler").forEach { chip(it).assertIsNotSelected() }
        onNode(hasText(AppText.feedPaylas())).assertIsNotEnabled()

        // Birden fazla dosya seçilir; sonra bir tane daha eklenir.
        onNode(hasText(AppText.feedFotografVideoSec())).performClick()
        waitForIdle()
        onNode(hasText(AppText.feedSeciliSayisi(2, 1))).assertExists()
        onNode(hasText(AppText.feedDahaEkle())).performClick()
        waitForIdle()
        onNode(hasText(AppText.feedSeciliSayisi(2, 2))).assertExists()
        (0..3).forEach { onNodeWithTag("draft-$it").assertExists() }

        // Videoyu kaldır: sıra korunur.
        onNode(hasContentDescription(AppText.feedKaldir() + " dans.mp4")).performClick()
        waitForIdle()
        onNode(hasText(AppText.feedSeciliSayisi(2, 1))).assertExists()
        onNodeWithTag("draft-3").assertDoesNotExist()

        // Tüm okul bütün sınıfları seçer; bir sınıfa dokununca o sınıf dışındakiler seçili kalır.
        chip(AppText.feedTumOkul()).performClick()
        waitForIdle()
        listOf(AppText.feedTumOkul(), "Papatyalar", "Gelincikler", "Laleler").forEach { chip(it).assertIsSelected() }
        onNode(hasText(AppText.feedTumOkulunVelileri())).assertExists()
        chip("Gelincikler").performClick()
        waitForIdle()
        chip(AppText.feedTumOkul()).assertIsNotSelected()
        chip("Gelincikler").assertIsNotSelected()
        chip("Papatyalar").assertIsSelected()
        chip("Laleler").assertIsSelected()

        onNode(hasText(AppText.feedPaylas())).assertIsEnabled().performClick()
        waitUntil(timeoutMillis = 5_000) { created.isNotEmpty() && uploads.size == 3 }
        waitForText("Bahçe")

        val req = created.single()
        assertEquals(setOf("g1", "g3"), req.groupIds.toSet())
        assertEquals(false, req.wholeSchool)
        assertEquals(listOf("image/jpeg", "image/png", "video/quicktime"), req.items.map { it.contentType })
        assertEquals(listOf(MediaKind.PHOTO, MediaKind.PHOTO, MediaKind.VIDEO), req.items.map { it.kind })
        assertEquals(listOf("0:10", "1:30", "2:40"), uploads.toList())
    }

    @Test
    fun wholeSchoolChipSendsWholeSchool() = runDesktopComposeUiTest(400, 1400) {
        val c = container()
        setContent {
            CompositionLocalProvider(LocalPickedFilesOverride provides { listOf(PickedFile("a.jpg", "image/jpeg", ByteArray(5))) }) {
                TestHost { FeedScreen(c, admin, onOpenMedia = {}) }
            }
        }
        waitForIdle()
        onNode(anyFab).performClick()
        waitForIdle()
        onNode(hasText(AppText.feedFotografVideoSec())).performClick()
        waitForIdle()
        chip(AppText.feedTumOkul()).performClick()
        waitForIdle()
        onNode(hasText(AppText.feedPaylas())).performClick()
        waitUntil(timeoutMillis = 5_000) { created.isNotEmpty() }
        assertEquals(true, created.single().wholeSchool)
        assertEquals(emptyList(), created.single().groupIds)
    }

    @Test
    fun teacherWithoutBroadcastSeesOnlyClassChips() = runDesktopComposeUiTest(400, 1200) {
        val c = container()
        // Kurum geneli izni olmayan personel (ör. servis paketiyle medya açılmış): "Tüm okul" çipi yok.
        val staff = Access(Fixtures.me(UserRole.STAFF, modules = listOf(app.kres.shared.model.StaffModule.MEDIA)).copy(groups = groups.take(2)))
        setContent { TestHost { FeedScreen(c, staff, onOpenMedia = {}) } }
        waitForIdle()
        kotlin.test.assertTrue(staff.canUploadMedia, "Medya modülü açık personel gönderi paylaşabilmeli")
        onNode(anyFab).performClick()
        waitForIdle()
        onNodeWithTag("audience-all").assertDoesNotExist()
        chip("Papatyalar").assertExists()
        chip("Gelincikler").assertExists()
    }
}
