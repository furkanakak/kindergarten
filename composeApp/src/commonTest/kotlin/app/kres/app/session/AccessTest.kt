package app.kres.app.session

import app.kres.app.Fixtures
import app.kres.app.ui.main.Tab
import app.kres.app.ui.main.tabsFor
import app.kres.shared.api.Api
import app.kres.shared.model.Feature
import app.kres.shared.model.Permission
import app.kres.shared.model.Role
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AccessTest {
    @Test
    fun guardianSeesTodayButNotClassroomOrFeesAdmin() {
        val access = Access(Fixtures.me(Role.GUARDIAN))
        assertEquals(listOf(Tab.TODAY, Tab.FEED, Tab.CALENDAR, Tab.MORE), tabsFor(access))
        assertTrue(access.showOwnFees)
        assertFalse(access.showFeesAdmin)
        assertTrue(access.canVote)
        assertFalse(access.canPublish)
    }

    @Test
    fun teacherIsTheBaseRoleButFeesNeedThePackage() {
        val access = Access(Fixtures.me(Role.TEACHER))
        assertEquals(listOf(Tab.CLASSROOM, Tab.FEED, Tab.CALENDAR, Tab.MORE), tabsFor(access))
        assertEquals(ClassroomSection.entries, access.classroomSections)
        assertFalse(access.showFeesAdmin)
        assertTrue(access.canBroadcastToOrganization)
        assertTrue(access.canEditMenu)
        assertTrue(Access(Fixtures.me(Role.TEACHER, permissions = listOf(Permission.FEES))).showFeesAdmin)
    }

    @Test
    fun driverOnlyGetsAttendanceAndHandover() {
        val access = Access(Fixtures.me(Role.DRIVER))
        assertEquals(listOf(ClassroomSection.ATTENDANCE, ClassroomSection.HANDOVER), access.classroomSections)
        assertFalse(access.can(Api.saveAttendance))
        assertTrue(access.can(Api.recordHandover))
    }

    /** KVKK: servis ve aidat personeli çocuğun fotoğrafını, raporunu ve sağlık verisini görmez (sözleşmedeki AccessRules). */
    @Test
    fun driverAndAccountantDoNotSeeChildCareData() {
        for (access in listOf(Access(Fixtures.me(Role.DRIVER)), Access(Fixtures.me(Role.STAFF, permissions = listOf(Permission.FEES))))) {
            assertFalse(access.showMedia, "${access.role} fotoğraf görmemeli")
            assertFalse(access.can(Api.childToday))
            assertFalse(access.can(Api.participantReports))
            assertFalse(access.can(Api.participantMedications))
            assertFalse(access.can(Api.participantVaccinations))
        }
    }

    @Test
    fun guardianManagesVaccinationCardTeacherOnlyReads() {
        val guardian = Access(Fixtures.me(Role.GUARDIAN))
        assertTrue(guardian.showChildVaccinations)
        assertTrue(guardian.canEditVaccinations)
        val teacher = Access(Fixtures.me(Role.TEACHER))
        assertTrue(teacher.can(Api.participantVaccinations))
        assertTrue(teacher.canEditVaccinations) // öğretmen temel rol: müdürün yapabildiğini yapar
    }

    @Test
    fun accountantWithFeesPermissionGetsFeesTab() {
        val access = Access(Fixtures.me(Role.STAFF, permissions = listOf(Permission.FEES)))
        assertEquals(Tab.FEES, tabsFor(access).first())
        assertTrue(access.showFeesAdmin)
    }

    @Test
    fun disabledFeatureHidesScreensEvenForAdmin() {
        val features = Feature.entries - Feature.FEES - Feature.MEDIA
        val access = Access(Fixtures.me(Role.ADMIN, features = features))
        assertFalse(access.showFeesAdmin)
        assertFalse(access.showMedia)
        assertFalse(access.canUploadMedia)
        assertTrue(access.showAnnouncements)
        assertTrue(access.canBroadcastToOrganization) // yönetici tüm izinlere sahip
    }

    @Test
    fun calendarTabDisappearsWhenEventsAndMenuAreOff() {
        val features = Feature.entries - Feature.EVENTS - Feature.MENU
        val access = Access(Fixtures.me(Role.GUARDIAN, features = features))
        assertFalse(Tab.CALENDAR in tabsFor(access))
    }

    @Test
    fun staffScreenIsAdminOnly() {
        assertTrue(Access(Fixtures.me(Role.ADMIN)).showStaff)
        assertFalse(Access(Fixtures.me(Role.TEACHER)).showStaff)
        // Personel yönetimi paket değildir: verilmiş gibi gelse de rolden hesaplanır.
        assertFalse(Access(Fixtures.me(Role.TEACHER, permissions = listOf(Permission.STAFF))).showStaff)
        assertFalse(Access(Fixtures.me(Role.GUARDIAN)).showStaff)
    }

    @Test
    fun packagesCombineWithTeacherRole() {
        val teacherDriver = Access(Fixtures.me(Role.TEACHER, permissions = listOf(Permission.TRANSPORT)))
        assertTrue(teacherDriver.can(Api.transportRoutes))
        assertTrue(teacherDriver.can(Api.saveAttendance))
        assertFalse(teacherDriver.can(Api.createRoute))
        assertFalse(Access(Fixtures.me(Role.TEACHER)).can(Api.transportRoutes))
    }
}
