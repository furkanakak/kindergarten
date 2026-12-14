package app.kres.app.ui.classroom

import app.kres.shared.model.GroupDto
import kotlin.test.Test
import kotlin.test.assertEquals

class GroupPickerTest {
    private val groups = listOf("Gelincikler", "Laleler", "Papatyalar", "Menekşeler").mapIndexed { i, n -> GroupDto("g$i", n) }

    @Test
    fun searchIgnoresCaseAndBlankShowsAll() {
        assertEquals(listOf("Laleler"), filterGroups(groups, "lale").map { it.name })
        assertEquals(listOf("Papatyalar"), filterGroups(groups, " PAPA ").map { it.name })
        assertEquals(groups, filterGroups(groups, "  "))
        assertEquals(emptyList(), filterGroups(groups, "Güller"))
    }
}
