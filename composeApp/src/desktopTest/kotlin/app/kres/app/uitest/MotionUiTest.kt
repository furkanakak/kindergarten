package app.kres.app.uitest

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.material3.Text
import app.kres.app.ui.design.motion.CountUpText
import app.kres.app.ui.design.motion.LocalReduceMotion
import app.kres.app.ui.design.motion.bounceCurve
import app.kres.app.ui.design.motion.pendingFirst
import app.kres.app.ui.design.motion.rememberCountUp
import app.kres.app.ui.design.motion.rememberReduceMotion
import app.kres.app.ui.design.motion.staggerDelay
import kotlin.test.Test
import kotlin.test.assertEquals

/** Hareket parçaları: hareketi azalt zorlanabilir, sayaç hedefte biter, yardımcı hesaplar doğru. */
@OptIn(ExperimentalTestApi::class)
class MotionUiTest {

    @Test
    fun reduceMotionLocalOverridesPlatform() = runComposeUiTest {
        var seen: Boolean? = null
        var forced: Boolean? = null
        setContent {
            seen = rememberReduceMotion()
            CompositionLocalProvider(LocalReduceMotion provides true) { forced = rememberReduceMotion() }
        }
        waitForIdle()
        assertEquals(false, seen, "masaüstünde sistem ayarı yok, hareket açık")
        assertEquals(true, forced)
    }

    @Test
    fun countUpEndsAtTarget() = runComposeUiTest {
        var target by mutableIntStateOf(3)
        val seen = mutableListOf<Int>()
        setContent {
            TestHost {
                val shown by rememberCountUp(target)
                seen += shown
                CountUpText(target, 13) { n, all -> "$n/$all geldi" }
                Text("göster $shown")
            }
        }
        onNodeWithText("3/13 geldi").assertIsDisplayed()
        mainClock.autoAdvance = false
        target = 13
        mainClock.advanceTimeBy(100)
        // Ara değerler görünür (3 ile 13 arasında), sonunda hedef.
        mainClock.advanceTimeBy(1000)
        onNodeWithText("13/13 geldi").assertIsDisplayed()
        onNodeWithText("göster 13").assertIsDisplayed()
        assert(seen.any { it in 4..12 }) { "sayaç arada saymadı: $seen" }
    }

    @Test
    fun countUpJumpsWhenReduceMotion() = runComposeUiTest {
        var target by mutableIntStateOf(1)
        val seen = mutableListOf<Int>()
        setContent {
            CompositionLocalProvider(LocalReduceMotion provides true) {
                TestHost {
                    val shown by rememberCountUp(target)
                    seen += shown
                    Text("göster $shown")
                }
            }
        }
        waitForIdle()
        target = 9
        waitForIdle()
        onNodeWithText("göster 9").assertIsDisplayed()
        assertEquals(listOf(1, 9), seen.distinct())
    }

    @Test
    fun helpers() {
        assertEquals(listOf(0, 50, 100, 150), (0..3).map { staggerDelay(it) })
        assertEquals(listOf("b", "d", "a", "c"), listOf("a", "b", "c", "d").pendingFirst { it == "a" || it == "c" })
        assertEquals(Triple(0f, 1f, 1f), bounceCurve(0f))
        assertEquals(Triple(0f, 1f, 1f), bounceCurve(1f))
    }
}
