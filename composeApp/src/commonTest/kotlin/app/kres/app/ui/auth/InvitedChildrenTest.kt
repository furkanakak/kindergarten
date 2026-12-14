package app.kres.app.ui.auth

import app.kres.shared.model.InvitedChild
import kotlin.test.Test
import kotlin.test.assertEquals

class InvitedChildrenTest {
    @Test
    fun tekDavetKardeslerinHepsiniSayar() {
        assertEquals("Defne (anne)", invitedChildren(listOf(InvitedChild("Defne", "Anne"))))
        assertEquals(
            "Defne (anne), Can (anne) ve Ela (anne)",
            invitedChildren(listOf(InvitedChild("Defne", "Anne"), InvitedChild("Can", "Anne"), InvitedChild("Ela", "Anne"))),
        )
    }
}
