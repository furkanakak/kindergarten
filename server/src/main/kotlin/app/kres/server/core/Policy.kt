package app.kres.server.core

import app.kres.server.auth.PlatformPrincipal
import app.kres.server.auth.UserPrincipal
import app.kres.server.db.*
import app.kres.shared.model.*
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.Instant
import org.jetbrains.exposed.sql.*
import java.util.UUID

/**
 * Bir isteği yapan kullanıcının o anki durumu: izinleri, kurumunda açık modüller ve
 * bekleyen KVKK onayı. Token yalnızca kimliği ve oturumu taşır; bunlar her istekte veritabanından okunur,
 * böylece yönetici bir izni ya da modülü kapattığında, oturum iptal edildiğinde etkisi hemen görülür.
 */
data class UserContext(
    val principal: UserPrincipal,
    val permissions: Set<Permission>,
    val features: Set<Feature>,
    /** Personelin açık modülleri (bkz. [staffModules]); veli için boş. */
    val modules: Set<StaffModule> = staffModules(principal.role, permissions, emptyList()),
    val consentRequired: Boolean,
    /** Kurum kapatıldıysa dolu: yalnızca `allowWhenClosed` uç noktaları çalışır. */
    val closure: OrganizationClosureDto? = null,
) {
    /** Birleşik roller: temel rol + paketten gelen (bkz. [effectiveRoles]). */
    val roles: Set<Role> = effectiveRoles(principal.role, permissions)

    fun has(permission: Permission) = permission in permissions
    fun has(feature: Feature) = feature in features

    /** Personelde modül açık mı? Veli için her zaman true: veli kendi çocuğunun verisini kurumda açık modüllerde görür. */
    fun has(module: StaffModule) = principal.role == Role.GUARDIAN || module in modules
}

/** Platform Yönetimi isteğini yapan ekip üyesi. */
data class PlatformContext(val principal: PlatformPrincipal, val displayName: String)

object Policy {

    /**
     * Oturum iptal edilmişse, süresi dolmuşsa ya da kullanıcı kapatılmışsa null döner (istek 401 alır).
     * Kurum askıdaysa ya da iptal edildiyse 403 `organization_suspended` fırlatır.
     */
    /** Hata kodu: token'ın bağlamı kapandı ama hesabın açık başka bağlamı var (oturum sürüyor). */
    const val CONTEXT_CLOSED = "context_closed"

    /** Hesabın açık başka bağlamı varsa [CONTEXT_CLOSED] hatası (oturum sürer), yoksa null (401: oturum biter). */
    private fun contextClosedOrNull(accountId: UUID): UserContext? {
        if (AccountStore.openMemberships(accountId).isNotEmpty()) {
            throw ApiException(HttpStatusCode.Unauthorized, CONTEXT_CLOSED, "Bu kurumdaki erişiminiz değişti; hesabınızın diğer kurumuna geçiliyor")
        }
        return null
    }

    fun load(principal: UserPrincipal, now: Instant): UserContext? {
        val sessionAccount = Sessions.activeAccount(principal.sessionId, now) ?: return null
        val row = Users.join(Organizations, JoinType.INNER, Users.orgId, Organizations.id)
            .select(Users.active, Users.orgId, Users.accountId, Users.role, Organizations.status, Organizations.closedAt, Organizations.deletionDueAt)
            .where { Users.id eq principal.userId }.singleOrNull()
            ?: return contextClosedOrNull(sessionAccount) // üyelik silinmiş (ör. kurum kalıcı silindi)
        // Token'daki üyelik bu oturumun hesabına ait ve token'daki kurumda olmalı.
        if (row[Users.orgId] != principal.orgId || row[Users.accountId] != sessionAccount) return null
        // Üyelik kapandıysa, rolü değiştiyse ya da kurum kapandıysa bu token artık geçmez. Hesabın açık başka bir
        // bağlamı varsa oturum sürer: istemci "context_closed" kodunu görünce bağlam listesini alıp oraya geçer.
        val roleChanged = row[Users.role] != principal.role.name
        if (!row[Users.active] || roleChanged || !isOrganizationOpen(row[Organizations.status], principal.role)) {
            if (!row[Users.active] || roleChanged) return contextClosedOrNull(sessionAccount)
            contextClosedOrNull(sessionAccount)
            requireOrganizationOpen(row[Organizations.status], principal.role)
        }
        val access = accessOf(principal.userId, principal.role)
        return UserContext(
            principal = principal,
            permissions = access.permissions,
            modules = access.modules,
            features = enabledFeatures(principal.orgId),
            consentRequired = consentRequired(principal),
            closure = closureOf(row[Organizations.status], row[Organizations.closedAt], row[Organizations.deletionDueAt]),
        )
    }

    /** Kişinin etkin izinleri ve açık modülleri: rolden, paketlerden ve müdürün kişiye açtığı modüllerden. */
    data class Access(val permissions: Set<Permission>, val modules: Set<StaffModule>)

    fun accessOf(userId: UUID, role: Role): Access {
        val granted = UserPermissions.select(UserPermissions.permission).where { UserPermissions.userId eq userId }
            .mapNotNull { row -> Permission.entries.find { it.name == row[UserPermissions.permission] } }
        val grantedModules = grantedModulesOf(userId)
        val permissions = effectivePermissions(role, granted, grantedModules)
        return Access(permissions, staffModules(role, permissions, grantedModules))
    }

    fun permissionsOf(userId: UUID, role: Role): Set<Permission> = accessOf(userId, role).permissions

    fun grantedModulesOf(userId: UUID): Set<StaffModule> =
        UserModules.select(UserModules.module).where { UserModules.userId eq userId }
            .mapNotNull { row -> StaffModule.entries.find { it.name == row[UserModules.module] } }
            .toSet()

    fun loadPlatform(principal: PlatformPrincipal, now: Instant): PlatformContext? {
        if (!Sessions.isActive(principal.sessionId, now)) return null
        val row = PlatformUsers.select(PlatformUsers.active, PlatformUsers.displayName, PlatformUsers.role)
            .where { PlatformUsers.id eq principal.userId }.singleOrNull() ?: return null
        if (!row[PlatformUsers.active] || row[PlatformUsers.role] != principal.role.name) return null
        return PlatformContext(principal, row[PlatformUsers.displayName])
    }

    /**
     * Pasif kurumun kullanıcıları giriş yapamaz ve API'yi kullanamaz. Kapatılan (silinmeyi bekleyen) kurumda
     * yalnızca kurum yöneticisi girebilir; o da yalnızca verileri dışa aktarabilir (bkz. [UserContext.closure]).
     */
    fun isOrganizationOpen(status: String, role: Role): Boolean = when (status) {
        OrganizationStatus.SUSPENDED.name -> false
        OrganizationStatus.CANCELLED.name -> role == Role.ADMIN
        else -> true
    }

    fun requireOrganizationOpen(status: String, role: Role) {
        if (!isOrganizationOpen(status, role)) {
            throw ApiException(HttpStatusCode.Forbidden, "organization_suspended", "Kurumunuzun hesabı şu anda kapalı. Kurum yönetiminizle iletişime geçin.")
        }
    }

    fun closureOf(status: String, closedAt: Instant?, deletionDueAt: Instant?): OrganizationClosureDto? =
        if (status == OrganizationStatus.CANCELLED.name && closedAt != null && deletionDueAt != null) OrganizationClosureDto(closedAt, deletionDueAt) else null

    /**
     * Kurumda çalışan modüller: kurumun açtıkları ile paketinin izin verdiklerinin kesişimi.
     * Platform bir modülü kuruma kapatırsa kurum yöneticisinin ayarı ne olursa olsun kapanır.
     */
    fun enabledFeatures(orgId: UUID): Set<Feature> =
        OrganizationFeatures.select(OrganizationFeatures.feature).where { OrganizationFeatures.orgId eq orgId }
            .mapNotNull { row -> Feature.entries.find { it.name == row[OrganizationFeatures.feature] } }
            .toSet() intersect entitledFeatures(orgId)

    /** Kurumun kullanabileceği modüller: paket (paket yoksa hepsi) + kuruma özel açılanlar - kapatılanlar. */
    fun entitledFeatures(orgId: UUID): Set<Feature> {
        val planId = Organizations.select(Organizations.planId).where { Organizations.id eq orgId }.singleOrNull()?.get(Organizations.planId)
        val base = if (planId == null) Feature.entries.toSet() else planFeatures(planId)
        val overrides = OrganizationFeatureOverrides.selectAll().where { OrganizationFeatureOverrides.orgId eq orgId }
            .mapNotNull { row -> Feature.entries.find { it.name == row[OrganizationFeatureOverrides.feature] }?.let { it to row[OrganizationFeatureOverrides.enabled] } }
        return base + overrides.filter { it.second }.map { it.first } - overrides.filter { !it.second }.map { it.first }.toSet()
    }

    fun planFeatures(planId: UUID): Set<Feature> =
        PlanFeatures.select(PlanFeatures.feature).where { PlanFeatures.planId eq planId }
            .mapNotNull { row -> Feature.entries.find { it.name == row[PlanFeatures.feature] } }.toSet()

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
    fun mediaConsent(orgId: UUID, participantIds: Collection<UUID>): Map<UUID, Boolean> =
        explicitConsent(orgId, ConsentPurpose.MEDIA, participantIds)

    /** Çocuğun sağlık verisi (ilaç, aşı) rızası; kural [mediaConsent] ile aynıdır. */
    fun healthConsent(orgId: UUID, participantIds: Collection<UUID>): Map<UUID, Boolean> =
        explicitConsent(orgId, ConsentPurpose.HEALTH, participantIds)

    private fun explicitConsent(orgId: UUID, purpose: ConsentPurpose, participantIds: Collection<UUID>): Map<UUID, Boolean> {
        if (participantIds.isEmpty()) return emptyMap()
        val doc = currentDocuments(orgId).firstOrNull {
            it[LegalDocuments.kind] == LegalDocumentKind.EXPLICIT_CONSENT.name && it[LegalDocuments.purpose] == purpose.name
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
