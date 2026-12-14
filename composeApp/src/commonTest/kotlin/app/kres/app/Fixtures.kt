package app.kres.app

import app.kres.shared.model.BrandPalettes
import app.kres.shared.model.BrandingDto
import app.kres.shared.model.Feature
import app.kres.shared.model.GroupDto
import app.kres.shared.model.MeResponse
import app.kres.shared.model.OrganizationDto
import app.kres.shared.model.ParticipantDto
import app.kres.shared.model.Permission
import app.kres.shared.model.Role
import app.kres.shared.model.StaffModule
import app.kres.shared.model.effectivePermissions
import app.kres.shared.model.staffModules
import app.kres.shared.model.UserDto

/*
 * Testlerde kullanılan sahte veriler. Bu dosya yalnızca test kaynak kümesindedir (commonTest);
 * uygulama paketine hiçbir zaman girmez.
 */
object Fixtures {
    val group = GroupDto(id = "g1", name = "Papatyalar", participantCount = 2)
    val child = ParticipantDto(id = "p1", groupId = "g1", firstName = "Defne", lastName = "Çelik", mediaConsent = true)

    fun me(
        role: Role,
        permissions: List<Permission> = emptyList(),
        modules: List<StaffModule> = emptyList(),
        features: List<Feature> = Feature.entries,
        consentRequired: Boolean = false,
    ) = MeResponse(
        user = UserDto(
            id = "u1",
            displayName = "Test Kullanıcı",
            role = role,
            permissions = effectivePermissions(role, permissions).sorted(),
            modules = staffModules(role, effectivePermissions(role, permissions), modules).sorted(),
        ),
        organization = OrganizationDto(
            id = "o1",
            name = "Papatya Çocuk Evi",
            kind = "kindergarten",
            timezone = "Europe/Istanbul",
            branding = BrandingDto(displayName = "Papatya Çocuk Evi", primaryColor = "#2F7D6D", palette = BrandPalettes.default.palette, paletteId = "orman", version = 1),
        ),
        groups = listOf(group),
        children = if (role == Role.GUARDIAN) listOf(child) else emptyList(),
        unreadNotifications = 0,
        enabledFeatures = features,
        consentRequired = consentRequired,
    )
}
