package app.kres.server.features

import app.kres.server.core.Branding
import app.kres.server.core.Policy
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
    val permissions = Policy.permissionsOf(this[Users.id], role)
    return UserDto(
        id = this[Users.id].toString(),
        displayName = this[Users.displayName],
        role = role,
        email = this[Users.email],
        phone = this[Users.phone],
        permissions = permissions.sorted(),
        roles = effectiveRoles(role, permissions).sorted(),
        photoUrl = this[Users.photoKey]?.let { storage.presignDownload(it) },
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
 * Alerji ve not gibi sağlık alanları yalnızca [AccessRules.canSeeHealth] izin veren role gönderilir.
 */
fun participantDtos(rows: List<ResultRow>, storage: ObjectStorage, viewer: Role): List<ParticipantDto> {
    if (rows.isEmpty()) return emptyList()
    val consent = Policy.mediaConsent(rows.first()[Participants.orgId], rows.map { it[Participants.id] })
    val health = AccessRules.canSeeHealth(viewer)
    // Alerji özeti sağlık kartından türetilir (tek doğru kaynak); sağlık verisini göremeyen role hiç sorgulanmaz.
    val allergies = if (health) HealthCard.allergySummaries(rows.map { it[Participants.id] }) else emptyMap()
    return rows.map { it.toParticipantDto(storage, consent[it[Participants.id]] ?: false, health, allergies[it[Participants.id]]) }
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

