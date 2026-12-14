package app.kres.app.ui.more

import app.kres.app.data.network.ApiException
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.fakes.FakeAuthRepository
import app.kres.app.session.SessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PhoneChangeViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun sendNeedsTenDigitsAndConfirmNeedsSentCode() {
        val s = PhoneChangeViewModel.UiState(phone = "53212345")
        assertFalse(s.canSend)
        assertTrue(s.copy(phone = "5321234567").canSend)
        assertFalse(s.copy(code = "123456").canConfirm) // kod gönderilmeden onay yok
        assertTrue(s.copy(code = "123456", sentTo = "+90").canConfirm)
        assertFalse(s.copy(code = "12345", sentTo = "+90").canConfirm)
    }

    @Test
    fun fullFlowSendsCodeConfirmsAndRefreshesSession() = runTest {
        val auth = FakeAuthRepository()
        val vm = PhoneChangeViewModel(auth, SessionManager(auth, InMemoryTokenStore("t"), MutableSharedFlow(), backgroundScope))

        vm.onPhoneChange("0532 123 45 67")
        vm.send()
        assertEquals("+90 5•• ••• •• 44", vm.state.value.sentTo)

        vm.onCodeChange("12-34 56 7")
        assertEquals("123456", vm.state.value.code)
        vm.confirm()

        assertEquals(listOf("phoneChangeCode:+90 532 123 45 67", "confirmPhone:123456"), auth.calls)
        assertTrue(vm.state.value.done)
        assertFalse(vm.state.value.busy)
    }

    @Test
    fun phoneIsKeptAsNationalDigitsAndSentWithChosenCountryCode() = runTest {
        val auth = FakeAuthRepository()
        val vm = PhoneChangeViewModel(auth, SessionManager(auth, InMemoryTokenStore("t"), MutableSharedFlow(), backgroundScope))
        vm.onCountryChange(app.kres.shared.model.PhoneNumbers.byIso("DE")!!)
        vm.onPhoneChange("0151 2345 6789")
        assertEquals("15123456789", vm.state.value.phone)
        vm.send()
        assertEquals("phoneChangeCode:+49 151 2345 6789", auth.calls.first())
    }

    @Test
    fun editingPhoneAfterSendingResetsCode() = runTest {
        val auth = FakeAuthRepository()
        val vm = PhoneChangeViewModel(auth, SessionManager(auth, InMemoryTokenStore("t"), MutableSharedFlow(), backgroundScope))
        vm.onPhoneChange("0532 123 45 67")
        vm.send()
        vm.onCodeChange("123456")

        vm.onPhoneChange("0533 123 45 67")

        assertNull(vm.state.value.sentTo)
        assertEquals("", vm.state.value.code)
    }

    @Test
    fun wrongCodeShowsErrorAndDoesNotFinish() = runTest {
        val auth = FakeAuthRepository(confirmPhone = { throw ApiException(400, "invalid_code", "Kod hatalı") })
        val vm = PhoneChangeViewModel(auth, SessionManager(auth, InMemoryTokenStore("t"), MutableSharedFlow(), backgroundScope))
        vm.onPhoneChange("0532 123 45 67")
        vm.send()
        vm.onCodeChange("000000")
        vm.confirm()

        assertEquals("Kod hatalı", vm.state.value.error)
        assertFalse(vm.state.value.done)
    }
}
