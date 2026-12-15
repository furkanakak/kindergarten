package app.kres.app.data.storage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ThemePreferenceTest {
    @Test
    fun defaultsToSystem() {
        assertEquals(ThemeMode.SYSTEM, ThemePreference(InMemoryCacheStore()).mode.value)
    }

    @Test
    fun choiceIsPersistedOnTheDeviceAndPublishedImmediately() {
        val store = InMemoryCacheStore()
        val pref = ThemePreference(store)
        pref.choose(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, pref.mode.value)
        // Uygulama yeniden açılınca aynı cihaz deposundan okunur.
        assertEquals(ThemeMode.DARK, ThemePreference(store).mode.value)
        pref.choose(ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, ThemePreference(store).mode.value)
    }

    @Test
    fun systemClearsTheStoredValueAndUnknownValuesFallBack() {
        val store = InMemoryCacheStore()
        val pref = ThemePreference(store)
        pref.choose(ThemeMode.DARK)
        pref.choose(ThemeMode.SYSTEM)
        assertNull(store.read("theme"))
        store.write("theme", "PURPLE")
        assertEquals(ThemeMode.SYSTEM, ThemePreference(store).mode.value)
    }
}
