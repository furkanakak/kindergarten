package app.kres.app.uitest

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import app.kres.app.ui.common.Avatar
import app.kres.app.ui.common.ChoiceRow
import app.kres.app.ui.common.ConfirmDialog
import app.kres.app.ui.common.DateSwitcher
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.ErrorState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LabeledValue
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.PhoneCodeInput
import app.kres.app.ui.common.ReasonDialog
import app.kres.app.ui.common.SectionCard
import app.kres.app.ui.common.StatusPill
import app.kres.shared.i18n.AppText
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Ortak bileşenlerin davranışı: hangi metin görünür, düğme ne zaman açık, tıklama hangi geri çağrıyı tetikler.
 * Piksel karşılaştırması yapılmaz; anlam ağacına (semantics) bakılır, böylece tema değişse de testler kırılmaz.
 */
@OptIn(ExperimentalTestApi::class)
class ComponentsUiTest {

    @Test
    fun errorStateShowsMessageAndRetries() = runComposeUiTest {
        var retries = 0
        setContent { TestHost { ErrorState("Sunucuya ulaşılamadı", onRetry = { retries++ }) } }

        onNodeWithText("Sunucuya ulaşılamadı").assertIsDisplayed()
        onNodeWithText(AppText.commonTekrarDene()).performClick()
        assertEquals(1, retries)
    }

    @Test
    fun loadStateViewShowsContentOnlyWhenReady() = runComposeUiTest {
        var state: LoadState<String> by mutableStateOf(LoadState.Loading)
        setContent { TestHost { LoadStateView(state, onRetry = {}) { Text("İçerik: $it") } } }

        onNodeWithText("İçerik", substring = true).assertDoesNotExist()

        state = LoadState.Failed("Bir hata oluştu")
        waitForIdle()
        onNodeWithText("Bir hata oluştu").assertIsDisplayed()
        onNodeWithText(AppText.commonTekrarDene()).assertIsDisplayed()

        state = LoadState.Ready("Papatyalar")
        waitForIdle()
        onNodeWithText("İçerik: Papatyalar").assertIsDisplayed()
        onNodeWithText("Bir hata oluştu").assertDoesNotExist()
    }

    @Test
    fun emptyStateSectionCardLabeledValueAndPillShowText() = runComposeUiTest {
        setContent {
            TestHost {
                Column {
                    EmptyState("Henüz duyuru yok")
                    SectionCard(title = "Bugün", trailing = { Text("3") }) { LabeledValue("Kahvaltı", "Hepsini yedi") }
                    StatusPill("Geldi", Color.Green)
                }
            }
        }
        onNodeWithText("Henüz duyuru yok").assertIsDisplayed()
        onNodeWithText("Bugün").assertIsDisplayed()
        onNodeWithText("3").assertIsDisplayed()
        onNodeWithText("Kahvaltı").assertIsDisplayed()
        onNodeWithText("Hepsini yedi").assertIsDisplayed()
        onNodeWithText("Geldi").assertIsDisplayed()
    }

    @Test
    fun avatarShowsInitialsWithoutPhoto() = runComposeUiTest {
        setContent { TestHost { Avatar("defne çelik ada", photoUrl = null) } }
        onNodeWithText("DÇ").assertIsDisplayed()
    }

    @Test
    fun choiceRowMarksSelectedItemAndReportsClicks() = runComposeUiTest {
        var selected by mutableStateOf("Papatyalar")
        setContent {
            TestHost { ChoiceRow(listOf("Papatyalar", "Laleler"), selected, label = { it }, onSelect = { selected = it }) }
        }
        onNodeWithText("Papatyalar").assertIsSelected()
        onNodeWithText("Laleler").assertIsNotSelected()

        onNodeWithText("Laleler").performClick()

        assertEquals("Laleler", selected)
        onNodeWithText("Laleler").assertIsSelected()
        onNodeWithText("Papatyalar").assertIsNotSelected()
    }

    @Test
    fun dateSwitcherBlocksFutureAndOffersTodayWhenAway() = runComposeUiTest {
        val today = LocalDate(2026, 12, 14)
        var date by mutableStateOf(today)
        setContent { TestHost { DateSwitcher(date = date, today = today, onChange = { date = it }) } }

        onNodeWithContentDescription(AppText.commonSonrakiGun()).assertIsNotEnabled()
        onNodeWithText(Format.date(today)).assertIsDisplayed()

        onNodeWithContentDescription(AppText.commonOncekiGun()).performClick()
        assertEquals(LocalDate(2026, 12, 13), date)
        onNodeWithContentDescription(AppText.commonSonrakiGun()).assertIsEnabled()

        // Bugünden uzaktayken "Bugün" düğmesi çıkar ve bugüne döndürür.
        onNodeWithText(Format.date(date)).assertIsDisplayed()
        onNodeWithText(AppText.commonBugun()).performClick()
        assertEquals(today, date)
    }

    @Test
    fun dateSwitcherAllowsFutureWhenAsked() = runComposeUiTest {
        val today = LocalDate(2026, 12, 14)
        var date by mutableStateOf(today)
        setContent { TestHost { DateSwitcher(date = date, today = today, onChange = { date = it }, allowFuture = true) } }

        onNodeWithContentDescription(AppText.commonSonrakiGun()).assertIsEnabled().performClick()
        assertEquals(LocalDate(2026, 12, 15), date)
    }

    @Test
    fun reasonDialogNeedsReasonAndTrimsIt() = runComposeUiTest {
        var confirmed: String? = null
        var dismissed = false
        setContent {
            TestHost {
                ReasonDialog(
                    title = "Ödemeyi iptal et", text = "Gerekçe yazın", label = "Gerekçe", confirm = "İptal et",
                    onConfirm = { confirmed = it }, onDismiss = { dismissed = true },
                )
            }
        }
        onNodeWithText("İptal et").assertIsNotEnabled()

        onNodeWithText("Gerekçe").performTextInput("  yanlış tutar  ")
        onNodeWithText("İptal et").assertIsEnabled().performClick()
        assertEquals("yanlış tutar", confirmed)

        onNodeWithText(AppText.commonVazgec()).performClick()
        assertEquals(true, dismissed)
    }

    @Test
    fun confirmDialogCallsTheRightCallback() = runComposeUiTest {
        var confirmed = 0
        var dismissed = 0
        setContent {
            TestHost { ConfirmDialog("Silinsin mi?", "Bu işlem geri alınamaz.", "Sil", onConfirm = { confirmed++ }, onDismiss = { dismissed++ }) }
        }
        onNodeWithText("Silinsin mi?").assertIsDisplayed()
        onNodeWithText("Bu işlem geri alınamaz.").assertIsDisplayed()
        onNodeWithText("Sil").performClick()
        onNodeWithText(AppText.commonVazgec()).performClick()
        assertEquals(1, confirmed)
        assertEquals(1, dismissed)
    }

    @Test
    fun phoneCodeInputSwitchesToResendAfterSending() = runComposeUiTest {
        var sentTo: String? by mutableStateOf(null)
        var code by mutableStateOf("")
        setContent {
            TestHost {
                PhoneCodeInput(
                    explanation = "Davet numaraya bağlı", code = code, onCodeChange = { code = it },
                    sentTo = sentTo, busy = false, onSend = { sentTo = "+90 5•• ••• •• 33" },
                )
            }
        }
        onNodeWithText("Davet numaraya bağlı").assertIsDisplayed()
        assertNull(sentTo)

        onNodeWithText(AppText.authKodGonder()).performClick()

        onNodeWithText(AppText.authKoduYenidenGonder()).assertIsDisplayed()
        onNodeWithText(AppText.authKodGonderildi("+90 5•• ••• •• 33")).assertIsDisplayed()
        onNodeWithText(AppText.authDogrulamaKodu()).performTextInput("123456")
        assertEquals("123456", code)
    }

    @Test
    fun phoneCodeSendButtonIsDisabledWhileBusy() = runComposeUiTest {
        setContent { TestHost { PhoneCodeInput(null, "", {}, sentTo = null, busy = true, onSend = {}) } }
        onNodeWithText(AppText.authKodGonder()).assertIsNotEnabled()
    }
}
