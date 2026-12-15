package app.kres.shared.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Onaylanan rol modeli: öğretmen temel rol, müdür = öğretmen + müdüre ait işler, paketler birleşir. */
class AccessModelTest {

    @Test
    fun admin_has_every_permission_regardless_of_grants() {
        assertEquals(Permission.entries.toSet(), effectivePermissions(Role.ADMIN, emptyList()))
    }

    @Test
    fun guardian_never_has_permissions_even_if_granted() {
        assertTrue(effectivePermissions(Role.GUARDIAN, Permission.entries).isEmpty())
        assertTrue(staffModules(Role.GUARDIAN, Permission.entries, StaffModule.entries).isEmpty())
    }

    @Test
    fun teacher_gets_classroom_permissions_but_not_admin_work() {
        val p = effectivePermissions(Role.TEACHER, emptyList())
        assertEquals(setOf(Permission.ENROLLMENT, Permission.ORG_BROADCAST, Permission.MENU, Permission.LESSON_PLAN, Permission.REPORTS, Permission.FEES), p)
        assertFalse(Permission.SETTINGS in p)
        assertFalse(Permission.STAFF in p)
    }

    @Test
    fun teacher_with_transport_package_is_also_a_driver() {
        val p = effectivePermissions(Role.TEACHER, listOf(Permission.TRANSPORT))
        assertTrue(Permission.TRANSPORT in p)
        assertEquals(setOf(Role.TEACHER, Role.DRIVER), effectiveRoles(Role.TEACHER, p))
    }

    @Test
    fun non_grantable_permissions_cannot_be_granted_to_staff() {
        val p = effectivePermissions(Role.STAFF, listOf(Permission.SETTINGS, Permission.STAFF))
        assertFalse(Permission.SETTINGS in p)
        assertFalse(Permission.STAFF in p)
    }

    @Test
    fun accounting_package_opens_enrollment_broadcast_menu_and_reports() {
        val p = effectivePermissions(Role.STAFF, listOf(Permission.FEES))
        assertEquals(setOf(Permission.FEES, Permission.ENROLLMENT, Permission.ORG_BROADCAST, Permission.MENU, Permission.REPORTS), p)
    }

    @Test
    fun driver_always_has_transport_but_not_reports() {
        val p = effectivePermissions(Role.DRIVER, emptyList())
        assertTrue(Permission.TRANSPORT in p)
        assertFalse(Permission.REPORTS in p)
        assertFalse(Permission.ENROLLMENT in p)
    }

    @Test
    fun granted_module_adds_matching_permission() {
        val p = effectivePermissions(Role.DRIVER, emptyList(), grantedModules = listOf(StaffModule.REPORTS))
        assertTrue(Permission.REPORTS in p)
    }

    @Test
    fun admin_and_guardian_roles_do_not_combine_with_driver() {
        assertEquals(setOf(Role.ADMIN), effectiveRoles(Role.ADMIN, listOf(Permission.TRANSPORT)))
        assertEquals(setOf(Role.GUARDIAN), effectiveRoles(Role.GUARDIAN, listOf(Permission.TRANSPORT)))
        assertEquals(setOf(Role.STAFF), effectiveRoles(Role.STAFF, emptyList()))
    }

    @Test
    fun admin_and_teacher_see_every_module() {
        assertEquals(StaffModule.entries.toSet(), staffModules(Role.ADMIN, emptyList(), emptyList()))
        assertEquals(StaffModule.entries.toSet(), staffModules(Role.TEACHER, emptyList(), emptyList()))
    }

    @Test
    fun staff_without_package_sees_only_base_modules() {
        assertEquals(StaffModules.BASE, staffModules(Role.STAFF, emptyList(), emptyList()))
    }

    @Test
    fun packages_and_grants_combine_for_staff() {
        val m = staffModules(Role.STAFF, listOf(Permission.FEES, Permission.TRANSPORT), listOf(StaffModule.MEDIA))
        assertTrue(m.containsAll(StaffModules.ACCOUNTING))
        assertTrue(m.containsAll(StaffModules.TRANSPORT))
        assertTrue(StaffModule.MEDIA in m)
        assertFalse(StaffModule.HEALTH in m)
    }

    @Test
    fun driver_sees_transport_modules_without_the_package_flag() {
        assertEquals(StaffModules.TRANSPORT, staffModules(Role.DRIVER, emptyList(), emptyList()))
    }

    @Test
    fun every_feature_maps_to_a_staff_module() {
        // when ifadesi tam olduğu için derlenir; burada eşlemenin beklenen gruplamaları korunur.
        assertEquals(StaffModule.DAILY_CARE, Feature.SLEEP.staffModule)
        assertEquals(StaffModule.DAILY_CARE, Feature.DEVELOPMENT.staffModule)
        assertEquals(StaffModule.HEALTH, Feature.VACCINATION.staffModule)
        assertEquals(StaffModule.PICKUP, Feature.HANDOVER.staffModule)
        assertEquals(StaffModule.ANNOUNCEMENTS, Feature.EVENTS.staffModule)
        assertEquals(StaffModule.entries.toSet(), Feature.entries.map { it.staffModule }.toSet() + StaffModule.REPORTS)
    }

    @Test
    fun packages_are_exactly_the_grantable_permissions() {
        assertEquals(listOf(Permission.FEES, Permission.TRANSPORT), Permission.packages)
    }

    @Test
    fun only_admin_manages_staff_and_assigns_roles() {
        Role.entries.forEach { actor ->
            assertEquals(actor == Role.ADMIN, AccessRules.canManageStaff(actor, Role.TEACHER), actor.name)
            assertEquals(if (actor == Role.ADMIN) AccessRules.STAFF_ROLES else emptySet(), AccessRules.assignableRoles(actor))
            assertEquals(if (actor == Role.ADMIN) Permission.packages.toSet() else emptySet(), AccessRules.grantablePermissions(actor, Permission.entries.toSet()))
            assertEquals(actor == Role.ADMIN, AccessRules.canAssignOrArchiveParticipant(actor))
        }
        assertFalse(Role.GUARDIAN in AccessRules.STAFF_ROLES)
    }

    @Test
    fun health_is_visible_to_guardian_and_staff_with_health_module() {
        assertTrue(AccessRules.canSeeHealth(Role.GUARDIAN, emptySet()))
        assertTrue(AccessRules.canSeeHealth(Role.STAFF, setOf(StaffModule.HEALTH)))
        assertFalse(AccessRules.canSeeHealth(Role.STAFF, StaffModules.ACCOUNTING))
    }

    @Test
    fun guardian_cannot_see_other_guardians_contact() {
        assertFalse(AccessRules.canSeeGuardianContact(Role.GUARDIAN))
        listOf(Role.ADMIN, Role.TEACHER, Role.STAFF, Role.DRIVER).forEach { assertTrue(AccessRules.canSeeGuardianContact(it)) }
    }

    @Test
    fun staff_opens_participant_only_with_enrollment_or_transport() {
        assertFalse(AccessRules.canOpenParticipant(Role.STAFF, emptySet()))
        assertTrue(AccessRules.canOpenParticipant(Role.STAFF, setOf(Permission.ENROLLMENT)))
        assertTrue(AccessRules.canOpenParticipant(Role.STAFF, setOf(Permission.TRANSPORT)))
        assertTrue(AccessRules.canOpenParticipant(Role.TEACHER, emptySet()))
    }

    @Test
    fun surfaces_split_guardian_from_institution() {
        assertEquals(AppSurface.PARENT, Role.GUARDIAN.surface)
        Role.entries.filter { it != Role.GUARDIAN }.forEach { assertEquals(AppSurface.INSTITUTION, it.surface) }
        assertEquals(TeacherScope.ALL_CLASSES, AccessRules.defaultTeacherScope)
    }
}
