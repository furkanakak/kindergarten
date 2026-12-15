package app.kres.app.ui.more

import app.kres.app.Fixtures
import app.kres.app.session.Access
import app.kres.shared.model.Feature
import app.kres.shared.model.Permission
import app.kres.shared.model.Role
import app.kres.shared.i18n.AppText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MenuGroupsTest {
    private fun titles(access: Access) = menuGroupsFor(access).map { it.title }
    private fun items(access: Access) = menuGroupsFor(access).flatMap { it.items }

    @Test
    fun guardianMenuGroups() {
        val access = Access(Fixtures.me(Role.GUARDIAN))
        val groups = menuGroupsFor(access)
        assertEquals(listOf(AppText.akisIletisim(), AppText.akisPlanlama(), access.selectedChild!!.firstName, AppText.akisHesap()), groups.map { it.title })
        assertEquals(listOf(MenuItem.ANNOUNCEMENTS, MenuItem.MESSAGES, MenuItem.POLLS), groups[0].items)
        assertEquals(listOf(MenuItem.EVENTS, MenuItem.LESSON_PLAN), groups[1].items)
        assertEquals(listOf(MenuItem.HOMEWORK, MenuItem.VACCINATIONS, MenuItem.OWN_FEES, MenuItem.MEETINGS), groups[2].items)
        assertEquals(listOf(MenuItem.MY_CHILDREN, MenuItem.PROFILE, MenuItem.SETTINGS), groups[3].items)
    }

    @Test
    fun adminMenuGroups() {
        val access = Access(Fixtures.me(Role.ADMIN))
        assertEquals(
            listOf(AppText.akisIletisim(), AppText.akisPlanlama(), AppText.akisKayitlar(), AppText.moreGrupYonetim(), AppText.akisHesap()),
            titles(access),
        )
        val all = items(access)
        assertTrue(MenuItem.FEES_ADMIN in all)
        assertTrue(MenuItem.STAFF in all)
        assertTrue(MenuItem.MEAL_LIST in all)
        assertTrue(MenuItem.CHILDREN in all)
        assertTrue(MenuItem.LESSON_PLAN in all)
    }

    @Test
    fun teacherHasNoStaffManagement() {
        assertFalse(MenuItem.STAFF in items(Access(Fixtures.me(Role.TEACHER))))
    }

    @Test
    fun accountantSeesFeesButNoStaffManagement() {
        val access = Access(Fixtures.me(Role.STAFF, permissions = listOf(Permission.FEES)))
        val all = items(access)
        assertTrue(MenuItem.FEES_ADMIN in all)
        assertFalse(MenuItem.STAFF in all)
    }

    @Test
    fun noItemRepeatsAndNoGroupIsEmpty() {
        for (role in Role.entries) {
            val access = Access(Fixtures.me(role))
            val all = items(access)
            assertEquals(all.distinct(), all, "$role")
            assertTrue(menuGroupsFor(access).all { it.items.isNotEmpty() }, "$role")
            assertTrue(MenuItem.SETTINGS in all, "$role")
        }
    }

    @Test
    fun closedModulesLeaveTheMenu() {
        val access = Access(Fixtures.me(Role.ADMIN, features = Feature.entries - Feature.EVENTS - Feature.MENU - Feature.POLLS - Feature.LESSON_PLAN))
        val all = items(access)
        assertFalse(MenuItem.LESSON_PLAN in all)
        assertFalse(MenuItem.EVENTS in all)
        assertFalse(MenuItem.MEAL_LIST in all)
        assertFalse(MenuItem.POLLS in all)
    }

    @Test
    fun homeworkIsInPlanningForStaffAndUnderTheChildForGuardians() {
        val teacher = menuGroupsFor(Access(Fixtures.me(Role.TEACHER)))
        assertTrue(MenuItem.HOMEWORK in teacher.first { it.title == AppText.akisPlanlama() }.items)
        val guardian = Access(Fixtures.me(Role.GUARDIAN))
        assertTrue(MenuItem.HOMEWORK in menuGroupsFor(guardian).first { it.title == guardian.selectedChild!!.firstName }.items)
        // Kurumda kapalıysa ya da kişinin modülü yoksa (muhasebe) menüde yok.
        assertFalse(MenuItem.HOMEWORK in items(Access(Fixtures.me(Role.ADMIN, features = Feature.entries - Feature.HOMEWORK))))
        assertFalse(MenuItem.HOMEWORK in items(Access(Fixtures.me(Role.GUARDIAN, features = Feature.entries - Feature.HOMEWORK))))
        assertFalse(MenuItem.HOMEWORK in items(Access(Fixtures.me(Role.STAFF, permissions = listOf(Permission.FEES)))))
    }

    @Test
    fun meetingsFollowTheModuleAndRole() {
        assertTrue(MenuItem.MEETINGS in items(Access(Fixtures.me(Role.TEACHER))))
        assertTrue(MenuItem.MEETINGS in items(Access(Fixtures.me(Role.ADMIN))))
        // Muhasebe/destek personeli görüşme defterini görmez; modül kapalıysa kimse görmez.
        assertFalse(MenuItem.MEETINGS in items(Access(Fixtures.me(Role.STAFF, permissions = listOf(Permission.FEES)))))
        assertFalse(MenuItem.MEETINGS in items(Access(Fixtures.me(Role.ADMIN, features = Feature.entries - Feature.MEETINGS))))
        assertFalse(MenuItem.MEETINGS in items(Access(Fixtures.me(Role.GUARDIAN, features = Feature.entries - Feature.MEETINGS))))
    }
}
