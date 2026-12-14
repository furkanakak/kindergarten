package app.kres.app.ui.common

import app.kres.app.data.network.ApiException
import app.kres.shared.i18n.AppText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class LoadStateTest {

    @Test
    fun successBecomesReady() = runTest {
        assertEquals(LoadState.Ready(3), loadState { 1 + 2 })
    }

    @Test
    fun apiErrorKeepsServerMessage() = runTest {
        val state = loadState<Int> { throw ApiException(403, "forbidden", "Bu işlem için yetkiniz yok") }
        assertEquals(LoadState.Failed("Bu işlem için yetkiniz yok"), state)
    }

    @Test
    fun unexpectedErrorBecomesGenericMessage() = runTest {
        val state = loadState<Int> { throw IllegalStateException("iç ayrıntı") }
        assertEquals(LoadState.Failed(AppText.commonBeklenmeyenBirHataOlustu()), state)
    }

    @Test
    fun cancellationIsNotSwallowed() = runTest {
        assertFailsWith<CancellationException> { attempt { throw CancellationException("ekrandan çıkıldı") } }
    }

    @Test
    fun valueOrNullOnlyForReady() {
        assertEquals("x", LoadState.Ready("x").valueOrNull)
        assertNull((LoadState.Loading as LoadState<String>).valueOrNull)
        assertNull((LoadState.Failed("hata") as LoadState<String>).valueOrNull)
    }
}
