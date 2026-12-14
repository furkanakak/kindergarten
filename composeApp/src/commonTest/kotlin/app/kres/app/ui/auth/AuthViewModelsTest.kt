package app.kres.app.ui.auth

import app.kres.app.data.network.ApiException
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.fakes.FakeAuthRepository
import app.kres.app.session.SessionManager
import app.kres.app.session.SessionState
import app.kres.shared.model.InvitePreviewResponse
import app.kres.shared.model.InvitedChild
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Giriş ve davet ekranlarının ViewModel'leri: düğme ne zaman açık, başarıda oturum açılıyor mu, hata gösteriliyor mu. */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelsTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val tokens = InMemoryTokenStore(null)

    private fun TestScope.session(auth: FakeAuthRepository) = SessionManager(auth, tokens, MutableSharedFlow(), backgroundScope)

    private val preview = InvitePreviewResponse(
        organizationName = "Papatya",
        children = listOf(InvitedChild("Defne", "Anne")),
        expiresAt = FakeAuthRepository.EXPIRES,
    )

    // ---------- Giriş ----------

    @Test
    fun loginNeedsEmailWithAtSignAndPassword() {
        val s = LoginViewModel.UiState()
        assertFalse(s.canSubmit)
        assertFalse(s.copy(email = "veli", password = "x").canSubmit)
        assertFalse(s.copy(email = "veli@papatya.test", password = "").canSubmit)
        assertTrue(s.copy(email = "veli@papatya.test", password = "x").canSubmit)
        assertFalse(s.copy(email = "veli@papatya.test", password = "x", busy = true).canSubmit)
    }

    @Test
    fun successfulLoginStoresTokenAndSignsIn() = runTest {
        val auth = FakeAuthRepository()
        val session = session(auth)
        val vm = LoginViewModel(auth, session)

        vm.onEmailChange("veli@papatya.test")
        vm.onPasswordChange("sifre1234")
        vm.submit()

        assertEquals(listOf("login:veli@papatya.test"), auth.calls)
        assertEquals("yeni-token", tokens.read())
        assertIs<SessionState.SignedIn>(session.state.value)
    }

    @Test
    fun failedLoginShowsServerMessageAndUnlocksForm() = runTest {
        val auth = FakeAuthRepository(login = { _, _ -> throw ApiException(401, "invalid_credentials", "E-posta ya da şifre hatalı") })
        val vm = LoginViewModel(auth, session(auth))

        vm.onEmailChange("veli@papatya.test")
        vm.onPasswordChange("yanlis")
        vm.submit()

        assertEquals("E-posta ya da şifre hatalı", vm.state.value.error)
        assertFalse(vm.state.value.busy)
        assertNull(tokens.read())

        // Kullanıcı yazmaya başlayınca hata kalkar.
        vm.onPasswordChange("yanlis2")
        assertNull(vm.state.value.error)
    }

    @Test
    fun submitIsIgnoredWhileFormIsIncomplete() = runTest {
        val auth = FakeAuthRepository()
        val vm = LoginViewModel(auth, session(auth))
        vm.onEmailChange("veli")
        vm.submit()
        assertTrue(auth.calls.isEmpty())
    }

    // ---------- Davet ----------

    @Test
    fun inviteCodeIsUppercasedAndChangingItClearsPreview() = runTest {
        val auth = FakeAuthRepository(preview = { preview })
        val vm = InviteViewModel(auth, session(auth))

        vm.onCodeChange("abc123")
        assertEquals("ABC123", vm.state.value.code)
        vm.checkCode()
        assertEquals(preview, vm.state.value.preview)

        vm.onCodeChange("ABC124")
        assertNull(vm.state.value.preview)
    }

    @Test
    fun newAccountNeedsNameEmailAndLongEnoughPassword() {
        val s = InviteViewModel.UiState(code = "ABC", preview = preview, displayName = "Ayşe", email = "ayse@x.com", password = "1234567")
        assertFalse(s.canRedeem)
        assertTrue(s.copy(password = "12345678").canRedeem)
        assertFalse(s.copy(password = "12345678", email = "ayse").canRedeem)
        assertFalse(s.copy(password = "12345678", displayName = " ").canRedeem)
        // Girişli kullanıcıdan ad ve şifre istenmez.
        assertTrue(InviteViewModel.UiState(code = "ABC", preview = preview, signedIn = true).canRedeem)
    }

    @Test
    fun phoneBoundInviteNeedsSixDigitCode() = runTest {
        val auth = FakeAuthRepository(preview = { preview.copy(phoneVerification = true, maskedPhone = "+90 5•• ••• •• 33") })
        val vm = InviteViewModel(auth, session(auth), signedIn = true)
        vm.onCodeChange("ABC")
        vm.checkCode()
        assertTrue(vm.state.value.needsPhoneCode)
        assertFalse(vm.state.value.canRedeem)

        vm.sendPhoneCode()
        assertEquals("+90 5•• ••• •• 33", vm.state.value.codeSentTo)

        vm.onPhoneCodeChange("12a34-56789")
        assertEquals("123456", vm.state.value.phoneCode)
        assertTrue(vm.state.value.canRedeem)
    }

    @Test
    fun redeemOpensAccountAndSignsIn() = runTest {
        val auth = FakeAuthRepository(preview = { preview })
        val session = session(auth)
        val vm = InviteViewModel(auth, session)
        vm.onCodeChange("abc")
        vm.checkCode()
        vm.onNameChange("Ayşe Yılmaz")
        vm.onEmailChange("ayse@x.com")
        vm.onPasswordChange("sifre1234")
        vm.redeem()

        assertEquals(listOf("preview:ABC", "redeem:ABC"), auth.calls)
        assertIs<SessionState.SignedIn>(session.state.value)
    }

    @Test
    fun signedInRedeemAcceptsInviteAndCallsBack() = runTest {
        val auth = FakeAuthRepository(preview = { preview.copy(phoneVerification = true) })
        var accepted = false
        val vm = InviteViewModel(auth, session(auth), signedIn = true, onAccepted = { accepted = true })
        vm.onCodeChange("abc")
        vm.checkCode()
        vm.onPhoneCodeChange("654321")
        vm.redeem()

        assertTrue("accept:ABC:654321" in auth.calls)
        assertTrue(accepted)
        assertFalse(vm.state.value.busy)
    }

    @Test
    fun unknownInviteCodeShowsError() = runTest {
        val auth = FakeAuthRepository(preview = { throw ApiException(404, "not_found", "Davet kodu bulunamadı") })
        val vm = InviteViewModel(auth, session(auth))
        vm.onCodeChange("YOK")
        vm.checkCode()
        assertEquals("Davet kodu bulunamadı", vm.state.value.error)
        assertNull(vm.state.value.preview)
        assertFalse(vm.state.value.busy)
    }
}
