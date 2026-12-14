package app.kres.app.ui.people

import app.kres.app.data.repository.PickedFile
import app.kres.app.ui.common.filterCountries
import app.kres.app.ui.more.ProfilePhotoViewModel
import app.kres.shared.model.GuardianChildDto
import app.kres.shared.model.GuardianSummaryDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PeopleScreensTest {
    private fun child(first: String, last: String) = GuardianChildDto(first, first, last, "Papatyalar", "Anne")

    private val list = listOf(
        GuardianSummaryDto("1", "Ayşe Çelik", phone = "+90 532 111 22 33", children = listOf(child("Defne", "Çelik"), child("Can", "Çelik"))),
        GuardianSummaryDto("2", "Murat Arslan", children = listOf(child("İpek", "Arslan"))),
    )

    @Test
    fun guardianSearchMatchesParentChildAndPhoneIgnoringTurkishLetters() {
        assertEquals(listOf("1"), filterGuardians(list, "ayse").map { it.userId })
        assertEquals(listOf("2"), filterGuardians(list, "ipek").map { it.userId })
        assertEquals(listOf("1"), filterGuardians(list, "çelik can").map { it.userId })
        assertEquals(listOf("1"), filterGuardians(list, "5321112233").map { it.userId })
        assertEquals(2, filterGuardians(list, " ").size)
        assertTrue(filterGuardians(list, "zeynep").isEmpty())
    }

    @Test
    fun countrySearchByNameIsoOrDialCode() {
        assertEquals(listOf("DE"), filterCountries("alman", "tr").map { it.iso })
        assertEquals(listOf("DE"), filterCountries("germany", "en").map { it.iso })
        assertTrue(filterCountries("+49", "tr").any { it.iso == "DE" })
        assertTrue(filterCountries("tr", "tr").any { it.iso == "TR" })
    }

    @Test
    fun profilePhotoMustBeJpegPngOrWebpUpToFiveMegabytes() {
        assertNull(ProfilePhotoViewModel.problemWith(PickedFile("a.png", "image/png", ByteArray(10))))
        assertNotNull(ProfilePhotoViewModel.problemWith(PickedFile("a.mp4", "video/mp4", ByteArray(10))))
        assertNotNull(ProfilePhotoViewModel.problemWith(PickedFile("a.jpg", "image/jpeg", ByteArray(6 * 1024 * 1024))))
    }
}
