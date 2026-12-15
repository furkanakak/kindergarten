package app.kres.app.uitest

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.kres.app.Fixtures
import app.kres.app.session.Access
import app.kres.app.ui.design.KConfirmDialog
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.polls.PollCreatePage
import app.kres.app.ui.polls.PollCreateTags
import app.kres.app.ui.polls.PollTags
import app.kres.shared.i18n.AppText
import app.kres.shared.model.CreatePollRequest
import app.kres.shared.model.Role
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Pencereler ve alt sayfalar: sağ üstteki çarpı ve Esc kapatır; yeni anket sayfasında geri / vazgeç akışı ve
 * yayınlama; boş yere dokununca yazı alanı odağı bırakır.
 */
@OptIn(ExperimentalTestApi::class)
class DialogsUiTest {
    private val staff = Access(Fixtures.me(Role.ADMIN))

    private fun DesktopComposeUiTest.gone(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty() }

    @Test
    fun closeButtonClosesABottomSheet() = runDesktopComposeUiTest(420, 800) {
        var visible by mutableStateOf(true)
        var dismissed = 0
        setContent { TestHost { KSheet(visible, onDismiss = { dismissed++; visible = false }, title = "Sınıf seç") { Text("Papatyalar") } } }

        onNodeWithText("Papatyalar").assertIsDisplayed()
        onNodeWithContentDescription(AppText.dialogKapat()).assertIsDisplayed().performClick()
        assertEquals(1, dismissed)
        gone("Papatyalar")
    }

    @Test
    fun closeButtonCancelsAConfirmDialog() = runDesktopComposeUiTest(420, 800) {
        var visible by mutableStateOf(true)
        var confirmed = 0
        var dismissed = 0
        setContent {
            TestHost {
                KConfirmDialog(
                    visible, "Silinsin mi?", "Geri alınamaz.", "Sil",
                    onConfirm = { confirmed++ }, onDismiss = { dismissed++; visible = false },
                )
            }
        }
        onNodeWithText("Silinsin mi?").assertIsDisplayed()
        onNodeWithContentDescription(AppText.dialogKapat()).performClick()
        assertEquals(0, confirmed)
        assertEquals(1, dismissed)
        gone("Silinsin mi?")
    }

    @Test
    fun escapeClosesASheetAndADialog() = runDesktopComposeUiTest(420, 800) {
        var sheet by mutableStateOf(true)
        var dialog by mutableStateOf(false)
        setContent {
            TestHost {
                KSheet(sheet, onDismiss = { sheet = false }, title = "Alt sayfa") { Text("Sayfa içeriği") }
                KConfirmDialog(dialog, "Pencere", null, "Tamam", onConfirm = {}, onDismiss = { dialog = false })
            }
        }
        onNodeWithText("Sayfa içeriği").performKeyInput { pressKey(Key.Escape) }
        gone("Sayfa içeriği")
        assertEquals(false, sheet)

        dialog = true
        waitForIdle()
        onNodeWithText("Pencere").performKeyInput { pressKey(Key.Escape) }
        gone("Pencere")
        assertEquals(false, dialog)
    }

    @Test
    fun tapOnEmptyAreaClearsFocus() = runDesktopComposeUiTest(420, 800) {
        var text by mutableStateOf("")
        setContent {
            TestHost {
                Column(Modifier.fillMaxSize()) {
                    KField(text, { text = it }, label = "Ad")
                    Spacer(Modifier.height(400.dp))
                }
            }
        }
        val field = onNode(hasSetTextAction())
        field.performClick()
        field.assertIsFocused()
        // Yazı alanının kendisine dokunmak odağı bırakmaz.
        field.performClick()
        field.assertIsFocused()

        onNode(isRoot()).performTouchInput { click(center.copy(y = height * 0.8f)) }
        field.assertIsNotFocused()
    }

    @Test
    fun tapOnEmptyAreaOfASheetClearsFocusWithoutClosingIt() = runDesktopComposeUiTest(420, 800) {
        var text by mutableStateOf("")
        var dismissed = 0
        setContent {
            TestHost {
                KSheet(true, onDismiss = { dismissed++ }, title = "Not ekle") {
                    KField(text, { text = it }, label = "Not")
                    Text("Açıklama metni")
                }
            }
        }
        val field = onNode(hasSetTextAction())
        field.performClick()
        field.assertIsFocused()
        onNodeWithText("Açıklama metni").performClick()
        field.assertIsNotFocused()
        assertEquals(0, dismissed)
    }

    @Test
    fun pollCreateBackWithoutChangesLeavesAtOnce() = runDesktopComposeUiTest(420, 900) {
        var backs = 0
        setContent { TestHost { PollCreatePage(staff, busy = false, onBack = { backs++ }, onCreate = {}) } }
        onNodeWithContentDescription(AppText.commonGeri()).performClick()
        assertEquals(1, backs)
        assertTrue(onAllNodes(hasText(AppText.dialogDegisikliklerSilinsinMi())).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun pollCreateBackWithChangesAsksBeforeDiscarding() = runDesktopComposeUiTest(420, 900) {
        var backs = 0
        setContent { TestHost { PollCreatePage(staff, busy = false, onBack = { backs++ }, onCreate = {}) } }
        onNodeWithTag(PollCreateTags.QUESTION).performClick()
        onNode(hasSetTextAction() and hasText(AppText.pollsSoru())).performTextInput("Gezi günü?")

        // Geri: sorulur, "düzenlemeye devam et" sayfada bırakır.
        onNodeWithContentDescription(AppText.commonGeri()).performClick()
        onNodeWithText(AppText.dialogDegisikliklerSilinsinMi()).assertIsDisplayed()
        onNodeWithText(AppText.dialogDuzenlemeyeDevamEt()).performClick()
        gone(AppText.dialogDegisikliklerSilinsinMi())
        assertEquals(0, backs)
        onNodeWithText("Gezi günü?").assertIsDisplayed()

        // Soru penceresindeki çarpı da vazgeçmektir.
        onNodeWithContentDescription(AppText.commonGeri()).performClick()
        onNodeWithContentDescription(AppText.dialogKapat()).performClick()
        gone(AppText.dialogDegisikliklerSilinsinMi())
        assertEquals(0, backs)

        // "Kaydetmeden çık" sayfayı kapatır.
        onNodeWithContentDescription(AppText.commonGeri()).performClick()
        onNodeWithText(AppText.dialogKaydetmedenCik()).performClick()
        assertEquals(1, backs)
    }

    @Test
    fun pollCreateEscapeWithChangesAsksFirst() = runDesktopComposeUiTest(420, 900) {
        var backs = 0
        setContent { TestHost { PollCreatePage(staff, busy = false, onBack = { backs++ }, onCreate = {}) } }
        val question = onNode(hasSetTextAction() and hasText(AppText.pollsSoru()))
        question.performTextInput("Gezi günü?")
        question.performKeyInput { pressKey(Key.Escape) }
        onNodeWithText(AppText.dialogDegisikliklerSilinsinMi()).assertIsDisplayed()
        assertEquals(0, backs)
        // Pencere açıkken Esc pencereyi kapatır, sayfa yerinde kalır.
        onNodeWithText(AppText.dialogDegisikliklerSilinsinMi()).performKeyInput { pressKey(Key.Escape) }
        gone(AppText.dialogDegisikliklerSilinsinMi())
        assertEquals(0, backs)
    }

    @Test
    fun pollCreatePublishesAllFieldsIncludingAnonymous() = runDesktopComposeUiTest(420, 1400) {
        var created: CreatePollRequest? = null
        setContent { TestHost { PollCreatePage(staff, busy = false, onBack = {}, onCreate = { created = it }) } }

        onNode(hasSetTextAction() and hasText(AppText.pollsSoru())).performTextInput("Gezi günü hangisi olsun?")
        onNode(hasSetTextAction() and hasText(AppText.pollsSecenek(1))).performTextInput("Salı")
        onNode(hasSetTextAction() and hasText(AppText.pollsSecenek(2))).performTextInput("Perşembe")
        onNodeWithTag(PollTags.ANONYMOUS_CHECK).performClick()
        onNodeWithText(AppText.pollsAnonimAciklama()).assertIsDisplayed()
        onNodeWithTag(PollCreateTags.PUBLISH).performClick()

        val request = assertNotNull(created)
        assertEquals("Gezi günü hangisi olsun?", request.question)
        assertEquals(listOf("Salı", "Perşembe"), request.options)
        assertEquals(true, request.anonymous)
        assertEquals(false, request.multipleChoice)
    }
}
