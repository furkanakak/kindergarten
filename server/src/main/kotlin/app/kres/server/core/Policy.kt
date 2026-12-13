package app.kres.server.core

import app.kres.server.auth.UserPrincipal
import app.kres.server.db.*
import app.kres.shared.model.*
import org.jetbrains.exposed.sql.*
import java.util.UUID

/**
 * Bir isteği yapan kullanıcının o anki durumu: izinleri, kurumunda açık modüller ve
 * bekleyen KVKK onayı. Token yalnızca kimliği taşır; bunlar her istekte veritabanından okunur,
 * böylece yönetici bir izni ya da modülü kapattığında etkisi hemen görülür.
 */
data class UserContext(
    val principal: UserPrincipal,
    val permissions: Set<Permission>,
    val features: Set<Feature>,
    val consentRequired: Boolean,
) {
    fun has(permission: Permission) = permission in permissions
    fun has(feature: Feature) = feature in features
}

object Policy {

    /** Kullanıcı pasifleştirildiyse null döner (oturumu artık geçersizdir). */
    fun load(principal: UserPrincipal): UserContext? {
        val active = Users.select(Users.active).where { Users.id eq principal.userId }.singleOrNull()?.get(Users.active) ?: return null
        if (!active) return null
        return UserContext(
            principal = principal,
            permissions = permissionsOf(principal.userId, principal.role),
            features = enabledFeatures(principal.orgId),
            consentRequired = consentRequired(principal),
        )
    }

    fun permissionsOf(userId: UUID, role: Role): Set<Permission> {
        val granted = UserPermissions.select(UserPermissions.permission).where { UserPermissions.userId eq userId }
            .mapNotNull { row -> Permission.entries.find { it.name == row[UserPermissions.permission] } }
        return effectivePermissions(role, granted)
    }

    fun enabledFeatures(orgId: UUID): Set<Feature> =
        OrganizationFeatures.select(OrganizationFeatures.feature).where { OrganizationFeatures.orgId eq orgId }
            .mapNotNull { row -> Feature.entries.find { it.name == row[OrganizationFeatures.feature] } }
            .toSet()

    // ---------- KVKK ----------

    /** Her (tür, amaç) için en son yayınlanmış sürüm. */
    fun currentDocuments(orgId: UUID): List<ResultRow> =
        LegalDocuments.selectAll().where { LegalDocuments.orgId eq orgId }.toList()
            .groupBy { it[LegalDocuments.kind] to it[LegalDocuments.purpose] }
            .values.map { versions -> versions.maxBy { it[LegalDocuments.version] } }
            .sortedWith(compareBy({ it[LegalDocuments.kind] != LegalDocumentKind.PRIVACY_NOTICE.name }, { it[LegalDocuments.purpose] }))

    /**
     * Kullanıcının hangi metinleri görmesi gerektiği:
     * - Aydınlatma metni herkese (veli ve personel).
     * - Açık rıza metinleri velilere (çocuğun verisine ilişkin rıza veliden alınır).
     */
    fun documentsFor(role: Role, orgId: UUID): List<ResultRow> =
        currentDocuments(orgId).filter {
            it[LegalDocuments.kind] == LegalDocumentKind.PRIVACY_NOTICE.name || role == Role.GUARDIAN
        }

    /** Belgedeki son karar (kullanıcı fikrini değiştirebilir; geçmiş saklanır). */
    fun latestDecisions(userId: UUID, documentIds: Collection<UUID>): Map<UUID, ResultRow> {
        if (documentIds.isEmpty()) return emptyMap()
        return ConsentDecisions.selectAll()
            .where { (ConsentDecisions.userId eq userId) and (ConsentDecisions.documentId inList documentIds) }
            .orderBy(ConsentDecisions.decidedAt, SortOrder.DESC)
            .toList()
            .distinctBy { it[ConsentDecisions.documentId] }
            .associateBy { it[ConsentDecisions.documentId] }
    }

    /**
     * Onay ekranı gerekiyor mu? Aydınlatma metni onaylanmamışsa ya da açık rıza metnine
     * henüz hiç karar verilmemişse evet. Açık rızayı reddetmek de bir karardır: uygulama açılır,
     * yalnızca o amaçla işlem yapılmaz.
     */
    fun consentRequired(user: UserPrincipal): Boolean {
        val docs = documentsFor(user.role, user.orgId)
        val decisions = latestDecisions(user.userId, docs.map { it[LegalDocuments.id] })
        return docs.any { doc ->
            val decision = decisions[doc[LegalDocuments.id]]
            when (doc[LegalDocuments.kind]) {
                LegalDocumentKind.PRIVACY_NOTICE.name -> decision?.get(ConsentDecisions.accepted) != true
                else -> decision == null
            }
        }
    }

    /**
     * Çocuğun fotoğraf/video rızası: güncel MEDIA açık rıza metnine en az bir veli onay vermiş
     * ve hiçbir veli reddetmemiş olmalı. Kurum metni yayınlamadıysa rıza yok sayılır.
     */
    fun mediaConsent(orgId: UUID, participantIds: Collection<UUID>): Map<UUID, Boolean> {
        if (participantIds.isEmpty()) return emptyMap()
        val doc = currentDocuments(orgId).firstOrNull {
            it[LegalDocuments.kind] == LegalDocumentKind.EXPLICIT_CONSENT.name && it[LegalDocuments.purpose] == ConsentPurpose.MEDIA.name
        } ?: return participantIds.associateWith { false }
        val docId = doc[LegalDocuments.id]

        val guardiansByChild = Guardianships.selectAll().where { Guardianships.participantId inList participantIds }
            .groupBy({ it[Guardianships.participantId] }, { it[Guardianships.userId] })
        val allGuardians = guardiansByChild.values.flatten().toSet()
        val decisionByGuardian: Map<UUID, Boolean> = if (allGuardians.isEmpty()) emptyMap() else
            ConsentDecisions.selectAll()
                .where { (ConsentDecisions.documentId eq docId) and (ConsentDecisions.userId inList allGuardians) }
                .orderBy(ConsentDecisions.decidedAt, SortOrder.DESC)
                .toList()
                .distinctBy { it[ConsentDecisions.userId] }
                .associate { it[ConsentDecisions.userId] to it[ConsentDecisions.accepted] }

        return participantIds.associateWith { child ->
            val decisions = guardiansByChild[child].orEmpty().mapNotNull { decisionByGuardian[it] }
            decisions.isNotEmpty() && decisions.all { it }
        }
    }
}
