package app.kres.server.features

import app.kres.server.core.Branding
import app.kres.server.core.Access
import app.kres.server.core.Policy
import app.kres.server.core.UserContext
import app.kres.server.db.*
import app.kres.server.storage.ObjectStorage
import app.kres.shared.model.*
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.selectAll
import java.util.UUID

// Satır → DTO dönüşümleri ve sık kullanılan küçük sorgular. Hepsi bir dbQuery içinde çağrılır.

/** Kullanıcı satırı → DTO. İzinler ayrı tablodan okunur (bkz. [Policy.permissionsOf]). */
fun ResultRow.toUserDto(storage: ObjectStorage): UserDto {
    val role = Role.valueOf(this[Users.role])
    val access = Policy.accessOf(this[Users.id], role)
    val permissions = access.permissions
    return UserDto(
        id = this[Users.id].toString(),
        displayName = this[Users.displayName],
        role = role,
        email = this[Users.email],
        phone = this[Users.phone],
        permissions = permissions.sorted(),
        roles = effectiveRoles(role, permissions).sorted(),
        photoUrl = this[Users.photoKey]?.let { storage.presignDownload(it) },
        modules = if (role == Role.GUARDIAN) emptyList() else access.modules.sorted(),
    )
}


fun ResultRow.toOrganizationDto(storage: ObjectStorage) = OrganizationDto(
    id = this[Organizations.id].toString(),
    name = this[Organizations.name],
    kind = this[Organizations.kind],
    timezone = this[Organizations.timezone],
    city = this[Organizations.city],
    branding = Branding.toDto(this, storage),
)

/**
 * Birden çok çocuk satırını, fotoğraf rızalarıyla birlikte tek seferde dönüştürür.
 * Alerji ve not gibi sağlık alanları yalnızca [AccessRules.canSeeHealth] izin veren kişiye ve onun sağlık kapsamındaki
 * çocuklar için gönderilir (bkz. [Access.healthScope]).
 */
fun participantDtos(rows: List<ResultRow>, storage: ObjectStorage, viewer: UserContext): List<ParticipantDto> {
    if (rows.isEmpty()) return emptyList()
    val ids = rows.map { it[Participants.id] }
    val consent = Policy.mediaConsent(rows.first()[Participants.orgId], ids)
    val scope = if (AccessRules.canSeeHealth(viewer.principal.role, viewer.modules)) Access.healthScope(viewer) else emptySet()
    val healthIds = if (scope == null) ids.toSet() else ids.filter { it in scope }.toSet()
    // Alerji özeti sağlık kartından türetilir (tek doğru kaynak); sağlık verisini göremeyen kişi için hiç sorgulanmaz.
    val allergies = if (healthIds.isEmpty()) emptyMap() else HealthCard.allergySummaries(healthIds)
    return rows.map {
        val id = it[Participants.id]
        it.toParticipantDto(storage, consent[id] ?: false, id in healthIds, allergies[id])
    }
}

private fun ResultRow.toParticipantDto(storage: ObjectStorage, mediaConsent: Boolean, includeHealth: Boolean, allergies: String?) = ParticipantDto(
    id = this[Participants.id].toString(),
    groupId = this[Participants.groupId].toString(),
    firstName = this[Participants.firstName],
    lastName = this[Participants.lastName],
    birthDate = this[Participants.birthDate],
    allergies = if (includeHealth) allergies else null,
    notes = if (includeHealth) this[Participants.notes] else null,
    photoUrl = this[Participants.photoKey]?.let { storage.presignDownload(it) },
    active = this[Participants.active],
    mediaConsent = mediaConsent,
)

val ResultRow.participantName: String get() = "${this[Participants.firstName]} ${this[Participants.lastName]}"

/** Kimlik → görünen ad; bir yanıtta çok sayıda ad gerektiğinde tek sorguda. */
fun userNames(ids: Collection<UUID?>): Map<UUID, String> {
    val set = ids.filterNotNull().toSet()
    if (set.isEmpty()) return emptyMap()
    return Users.select(Users.id, Users.displayName).where { Users.id inList set }
        .associate { it[Users.id] to it[Users.displayName] }
}

fun participantNames(ids: Collection<UUID>): Map<UUID, String> {
    val set = ids.toSet()
    if (set.isEmpty()) return emptyMap()
    return Participants.select(Participants.id, Participants.firstName, Participants.lastName)
        .where { Participants.id inList set }
        .associate { it[Participants.id] to it.participantName }
}

fun groupNames(ids: Collection<UUID?>): Map<UUID, String> {
    val set = ids.filterNotNull().toSet()
    if (set.isEmpty()) return emptyMap()
    return Groups.select(Groups.id, Groups.name).where { Groups.id inList set }.associate { it[Groups.id] to it[Groups.name] }
}

