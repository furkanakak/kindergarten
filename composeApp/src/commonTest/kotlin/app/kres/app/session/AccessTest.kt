package app.kres.app.session

import app.kres.app.Fixtures
import app.kres.app.ui.main.Tab
import app.kres.app.ui.main.tabsFor
import app.kres.shared.api.Api
import app.kres.shared.model.BrandPalettes
import app.kres.shared.model.ContextDto
import app.kres.shared.model.ContextOrganizationDto
import app.kres.shared.model.Feature
import app.kres.shared.model.Permission
import app.kres.shared.model.Role
import app.kres.shared.model.StaffModule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AccessTest {
    @Test
    fun guardianSeesTodayButNotClassroomOrFeesAdmin() {
        val access = Access(Fixtures.me(Role.GUARDIAN))
        assertEquals(listOf(Tab.HOME, Tab.FEED, Tab.NOTIFICATIONS, Tab.MORE), tabsFor(access))
        assertTrue(access.showOwnFees)
        assertFalse(access.showFeesAdmin)
        assertTrue(access.canVote)
        assertFalse(access.canPublish)
    }

    @Test
    fun teacherSeesEveryModule() {
        val access = Access(Fixtures.me(Role.TEACHER))
        assertEquals(listOf(Tab.TODAY, Tab.ATTENDANCE, Tab.FEED, Tab.MORE), tabsFor(access))
        assertEquals(ClassroomSection.entries, access.classroomSections)
        assertTrue(access.showFeesAdmin)
        assertTrue(access.canBroadcastToOrganization)
        assertTrue(access.canEditMenu)
        assertTrue(access.can(Api.transportRoutes))
        assertFalse(access.can(Api.createRoute))
        assertFalse(access.can(Api.deleteParticipant))
    }

    @Test
    fun driverGetsAttendanceHandoverAndMessages() {
        val access = Access(Fixtures.me(Role.DRIVER))
        assertEquals(listOf(ClassroomSection.ATTENDANCE, ClassroomSection.HANDOVER), access.classroomSections)
        assertTrue(access.can(Api.saveAttendance))
        assertTrue(access.can(Api.recordHandover))
        assertTrue(access.can(Api.pickupPeople))
        assertTrue(access.showMessages)
        assertFalse(access.can(Api.bulletins))
        assertFalse(access.showPolls)
    }

    /** KVKK: servis ve muhasebe çocuğun fotoğrafını, günlük bakımını ve sağlık verisini görmez. */
    @Test
    fun driverAndAccountantDoNotSeeChildCareData() {
        for (access in listOf(Access(Fixtures.me(Role.DRIVER)), Access(Fixtures.me(Role.STAFF, permissions = listOf(Permission.FEES))))) {
            assertFalse(access.showMedia, "${access.role} fotoğraf görmemeli")
            assertFalse(access.can(Api.childToday))
            assertFalse(access.can(Api.participantReports))
            assertFalse(access.can(Api.participantMedications))
            assertFalse(access.can(Api.participantVaccinations))
            assertFalse(access.can(Api.healthCard))
            assertFalse(access.can(Api.approvals))
        }
    }

    @Test
    fun adminCanOpenAHiddenModuleForOnePerson() {
        val accountant = Access(Fixtures.me(Role.STAFF, permissions = listOf(Permission.FEES), modules = listOf(StaffModule.HEALTH)))
        assertTrue(accountant.can(Api.healthCard))
        assertFalse(accountant.can(Api.childToday))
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
    fun accountantHasNoFeedTab() {
        // Muhasebe fotoğraf görmez (KVKK): Akış sekmesi yok; aidat Menü › Yönetim'de.
        val access = Access(Fixtures.me(Role.STAFF, permissions = listOf(Permission.FEES)))
        assertEquals(listOf(Tab.TODAY, Tab.ATTENDANCE, Tab.MORE), tabsFor(access))
        assertTrue(access.showFeesAdmin)
    }

    @Test
    fun driverSeesTodayAndAttendanceButNotFeed() {
        assertEquals(listOf(Tab.TODAY, Tab.ATTENDANCE, Tab.MORE), tabsFor(Access(Fixtures.me(Role.DRIVER))))
    }

    @Test
    fun feedTabDisappearsWhenMediaIsOff() {
        val guardian = Access(Fixtures.me(Role.GUARDIAN, features = Feature.entries - Feature.MEDIA))
        assertEquals(listOf(Tab.HOME, Tab.NOTIFICATIONS, Tab.MORE), tabsFor(guardian))
        val admin = Access(Fixtures.me(Role.ADMIN, features = Feature.entries - Feature.MEDIA))
        assertFalse(Tab.FEED in tabsFor(admin))
    }

    @Test
    fun onlyAdminSeesAllClassesAndOnlyGuardianSetsPickupPlan() {
        assertTrue(Access(Fixtures.me(Role.ADMIN)).canSeeAllClasses)
        assertFalse(Access(Fixtures.me(Role.TEACHER)).canSeeAllClasses)
        assertTrue(Access(Fixtures.me(Role.GUARDIAN)).canSetPickupPlan)
        assertFalse(Access(Fixtures.me(Role.TEACHER)).canSetPickupPlan)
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
    fun tabsNeverRepeatAndAlwaysEndWithMenu() {
        for (role in Role.entries) {
            val tabs = tabsFor(Access(Fixtures.me(role)))
            assertEquals(tabs.distinct(), tabs, "$role")
            assertEquals(Tab.MORE, tabs.last(), "$role")
            assertTrue(tabs.size <= 4, "$role: $tabs")
        }
    }

    @Test
    fun onlyGuardianHasNotifications() {
        // Bildirim tek yönlü: kurum gönderir, veli alır. Personelin hiçbir rolünde bildirim sekmesi/kutusu yok.
        assertTrue(Access(Fixtures.me(Role.GUARDIAN)).showNotifications)
        for (role in Role.entries - Role.GUARDIAN) {
            val access = Access(Fixtures.me(role, permissions = Permission.entries))
            assertFalse(access.showNotifications, "$role")
            assertFalse(Tab.NOTIFICATIONS in tabsFor(access), "$role")
            assertFalse(access.can(Api.notifications) || access.can(Api.notificationSummary) || access.can(Api.notificationPreferences), "$role")
        }
    }

    @Test
    fun guardianAndTeacherAccountSeesNotificationsOnlyInGuardianContext() {
        val org = ContextOrganizationDto("o1", "Papatya", null, BrandPalettes.default.palette.primary, BrandPalettes.default.palette)
        val contexts = listOf(ContextDto("m-veli", Role.GUARDIAN, org), ContextDto("m-ogretmen", Role.TEACHER, org))
        val asTeacher = Access(Fixtures.me(Role.TEACHER).copy(contexts = contexts.map { it.copy(current = it.role == Role.TEACHER) }))
        val asGuardian = Access(Fixtures.me(Role.GUARDIAN).copy(contexts = contexts.map { it.copy(current = it.role == Role.GUARDIAN) }))
        assertFalse(Tab.NOTIFICATIONS in tabsFor(asTeacher))
        assertTrue(Tab.NOTIFICATIONS in tabsFor(asGuardian))
        // Cihaz hesabındır: veli bağlamı olan hesap, öğretmen bağlamındayken de anlık bildirim için kaydolur.
        assertTrue(asTeacher.hasGuardianContext)
        assertFalse(Access(Fixtures.me(Role.TEACHER)).hasGuardianContext)
    }

    @Test
    fun mealListLivesOutsideCalendar() {
        // Yemek listesi kendi ekranında: yalnız yemek listesi açık kurumda takvim sekmesi yok, Menü'den açılır.
        val access = Access(Fixtures.me(Role.GUARDIAN, features = Feature.entries - Feature.EVENTS))
        assertTrue(access.showMenu)
        assertEquals(listOf(Tab.HOME, Tab.FEED, Tab.NOTIFICATIONS, Tab.MORE), tabsFor(access))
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
    }

    @Test
    fun onlyGuardianGivesMedicationInstructions() {
        assertTrue(Access(Fixtures.me(Role.GUARDIAN)).canAddMedication)
        assertFalse(Access(Fixtures.me(Role.TEACHER)).canAddMedication)
        assertTrue(Access(Fixtures.me(Role.GUARDIAN)).canCancelMedication)
    }
}
