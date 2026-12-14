package app.kres.server.core

import app.kres.server.auth.UserPrincipal
import app.kres.server.db.*
import app.kres.shared.model.AccessRules
import app.kres.shared.model.Permission
import app.kres.shared.model.Role
import app.kres.shared.model.TeacherScope
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.selectAll
import java.util.UUID

/**
 * Veri düzeyi yetki kuralları. Tümü sunucuda uygulanır; istemciye güvenilmez. Kimin hangi sınıfı ve çocuğu
 * gördüğünün tek kaynağı bu nesnedir (bkz. shared AccessRules):
 *
 * - Müdür ve öğretmen: kurumdaki bütün sınıflar ve çocuklar. "Öğretmen yalnızca kendi sınıfı" kurum ayarı
 *   gelirse kapsam [teacherScope]'tan okunur; burada atanmış sınıflara daralır, başka hiçbir yer değişmez.
 * - Paket personeli (muhasebe): bütün sınıflar; hangi modülleri kullanabileceğini [UserContext.modules] sınırlar
 *   (ör. günlük bakım ve fotoğraflar muhasebeye kapalıdır).
 * - Servis (servis görevlisi ya da servis paketli personel): yalnızca kendi rotalarındaki çocuklar ve onların sınıfları.
 *   Servis paketli öğretmen öğretmen kapsamında kalır (roller birleşir, kapsam genişler).
 * - Veli: yalnızca kendi çocukları (fotoğraf dahil: yalnızca çocuğunun etiketli olduğu medya).
 * - Müdürün sildiği çocuk (30 gün geri alınabilir) hiç kimseye görünmez; yalnızca silinenler listesinde durur.
 * - Sağlık verisi: kurum "öğretmen yalnız kendi sınıfında" ayarını açtıysa öğretmen başka sınıfın sağlık ve ilaç
 *   verisini görmez ([requireHealthScope]).
 *
 * Bu fonksiyonlar bir `dbQuery` içinden çağrılır.
 */
object Access {

    /** Öğretmenin veri kapsamı. Kurum ayarı eklenene kadar herkes için [AccessRules.defaultTeacherScope]. */
    @Suppress("UNUSED_PARAMETER")
    fun teacherScope(orgId: UUID): TeacherScope = AccessRules.defaultTeacherScope

    /**
     * Personelin görebildiği çocuklar: null = kurumdaki bütün çocuklar; dolu küme = yalnızca bunlar.
     * Veli için kullanılmaz ([childIds]).
     */
    fun staffChildScope(ctx: UserContext): Set<UUID>? {
        val user = ctx.principal
        val wide = when (user.role) {
            Role.ADMIN -> true
            Role.TEACHER -> teacherScope(user.orgId) == TeacherScope.ALL_CLASSES
            // Paket personeli: muhasebe paketi kayıt bilgisini (bütün çocuklar) açar; servis yalnızca rotasını görür.
            Role.STAFF, Role.DRIVER -> Permission.ENROLLMENT in ctx.permissions
            Role.GUARDIAN -> false
        }
        if (wide) return null
        val own = buildSet {
            if (user.role == Role.TEACHER) {
                val groups = assignedGroupIds(user.userId)
                if (groups.isNotEmpty()) addAll(Participants.select(Participants.id).where { Participants.groupId inList groups }.map { it[Participants.id] })
            }
            if (Role.DRIVER in ctx.roles) addAll(routeChildIds(user.userId))
        }
        return own
    }

    /**
     * Duyuru, etkinlik, anket, bülten ve onay formlarının kitlesi için gruplar. Hiçbir çocuğa bağlı olmayan veli
     * (müdür son çocuğundan da ayırdı) için null: kurum geneli içerik dahil hiçbir şey görmez.
     */
    fun audienceGroups(ctx: UserContext): Set<UUID>? =
        if (ctx.principal.role == Role.GUARDIAN && childIds(ctx.principal).isEmpty()) null else groupIds(ctx)

    fun groupIds(ctx: UserContext): Set<UUID> {
        val user = ctx.principal
        if (user.role == Role.GUARDIAN) {
            // Veli yalnızca okulda kaydı süren (arşivlenmemiş) çocuklarının sınıflarını görür: ayrılan çocuğun
            // eski sınıfının yeni duyuru, etkinlik ve anketleri veliye gitmez. Çocuğun kendi geçmişi açık kalır.
            val children = childIds(user)
            return if (children.isEmpty()) emptySet()
            else Participants.select(Participants.groupId).where { (Participants.id inList children) and (Participants.active eq true) }
                .map { it[Participants.groupId] }.toSet()
        }
        val scope = staffChildScope(ctx)
            ?: return Groups.select(Groups.id).where { Groups.orgId eq user.orgId }.map { it[Groups.id] }.toSet()
        val fromChildren = if (scope.isEmpty()) emptySet()
        else Participants.select(Participants.groupId).where { Participants.id inList scope }.map { it[Participants.groupId] }.toSet()
        val assigned = if (user.role == Role.TEACHER) assignedGroupIds(user.userId) else emptySet()
        return fromChildren + assigned
    }

    /** Müdürün öğretmene atadığı sınıflar (öğretmen adlarını göstermek ve bildirimleri yönlendirmek için). */
    fun assignedGroupIds(userId: UUID): Set<UUID> =
        StaffGroups.select(StaffGroups.groupId).where { StaffGroups.userId eq userId }.map { it[StaffGroups.groupId] }.toSet()

    /** Kişinin sürdüğü rotalardaki çocuklar. */
    fun routeChildIds(userId: UUID): Set<UUID> =
        RouteStops.join(RouteDrivers, JoinType.INNER, RouteStops.routeId, RouteDrivers.routeId)
            .select(RouteStops.participantId).where { RouteDrivers.userId eq userId }
            .map { it[RouteStops.participantId] }.toSet()

    fun childIds(user: UserPrincipal): Set<UUID> =
        Guardianships.join(Participants, JoinType.INNER, Guardianships.participantId, Participants.id)
            .select(Guardianships.participantId)
            .where { (Guardianships.userId eq user.userId) and Participants.deletedAt.isNull() }
            .map { it[Guardianships.participantId] }.toSet()

    /**
     * Teslim işlerinin (servis teslimi, teslim alacak kişiler) kapsamı. Servis görevlisi olan kişi, öğretmen değilse,
     * yalnızca rotasındaki çocuklar için çalışır: muhasebe paketi kayıt bilgisini (bütün çocuklar) açsa da teslim
     * kapsamını genişletmez. Müdür, öğretmen ve veli için değişmez.
     */
    val UserContext.pickup: UserContext
        get() = if (principal.role == Role.ADMIN || principal.role == Role.TEACHER || Role.DRIVER !in roles) this
        else copy(permissions = permissions - Permission.ENROLLMENT)

    /** Kurum öğretmenin sağlık ve ilaç verisini yalnız kendi sınıfında görmesini istiyor mu? (KVKK ölçülülük) */
    fun teacherHealthOwnClassOnly(orgId: UUID): Boolean =
        Organizations.select(Organizations.teacherHealthOwnClass).where { Organizations.id eq orgId }.single()[Organizations.teacherHealthOwnClass]

    /**
     * Sağlık verisini (sağlık kartı, ilaç, aşı, alerji) görebileceği çocuklar: null = kapsamındaki hepsi. Kurum ayarı
     * açıksa öğretmen yalnız atandığı sınıfların çocuklarını görür; müdür, veli ve sağlık modülü açılmış diğer personel
     * etkilenmez.
     */
    fun healthScope(ctx: UserContext): Set<UUID>? {
        val user = ctx.principal
        if (user.role != Role.TEACHER || !teacherHealthOwnClassOnly(user.orgId)) return null
        val groups = assignedGroupIds(user.userId)
        return if (groups.isEmpty()) emptySet()
        else Participants.select(Participants.id).where { Participants.groupId inList groups }.map { it[Participants.id] }.toSet()
    }

    /** Sağlık verisi okuma / yazma: [requireParticipant] + [healthScope]. Kapsam dışıysa 403. */
    fun requireHealthScope(ctx: UserContext, participantId: UUID): ResultRow {
        val row = requireParticipant(ctx, participantId)
        if (healthScope(ctx)?.contains(participantId) == false) forbidden("Bu çocuğun sağlık verisini yalnızca sınıfının öğretmenleri görebilir")
        return row
    }

    /** Personelin bir grup üzerinde çalışma yetkisi. Veliye her zaman kapalı. */
    fun requireStaffGroup(ctx: UserContext, groupId: UUID): ResultRow {
        val user = ctx.principal
        val group = Groups.selectAll().where { (Groups.id eq groupId) and (Groups.orgId eq user.orgId) }.singleOrNull()
            ?: notFound("Grup bulunamadı")
        if (user.role == Role.GUARDIAN) forbidden()
        if (staffChildScope(ctx) != null && groupId !in groupIds(ctx)) forbidden("Bu sınıfa erişiminiz yok")
        return group
    }

    /**
     * Bir grubun, kişinin görebildiği aktif çocukları. Servis bir sınıfın yalnızca kendi rotasındaki çocuklarını görür.
     */
    fun visibleChildrenOf(ctx: UserContext, groupId: UUID, includeInactive: Boolean = false): List<ResultRow> {
        val scope = staffChildScope(ctx)
        return Participants.selectAll()
            .where {
                var op = (Participants.groupId eq groupId) and Participants.deletedAt.isNull()
                if (!includeInactive) op = op and (Participants.active eq true)
                if (scope != null) op = op and (Participants.id inList scope)
                op
            }
            .orderBy(Participants.firstName).toList()
    }

    /** Okuma yetkisi: velinin çocuğu ya da personelin kapsamındaki çocuk. */
    fun requireParticipant(ctx: UserContext, participantId: UUID): ResultRow {
        val user = ctx.principal
        val row = Participants.selectAll()
            .where { (Participants.id eq participantId) and (Participants.orgId eq user.orgId) and Participants.deletedAt.isNull() }
            .singleOrNull() ?: notFound("Çocuk bulunamadı")
        val allowed = if (user.role == Role.GUARDIAN) isGuardianOf(user, participantId)
        else staffChildScope(ctx)?.contains(participantId) ?: true
        if (!allowed) notFound("Çocuk bulunamadı") // Varlığını da sızdırmayalım.
        return row
    }

    /**
     * Yeni kayıt yazma (devamsızlık, ilaç, aşı, teslim, izin, fotoğraf etiketi ...) yalnızca kaydı süren çocuk için.
     * Arşivlenen (ayrılan) çocuğun geçmişi okunur ama üzerine yeni kayıt açılmaz: 409 `participant_archived`.
     */
    fun requireActive(participant: ResultRow) {
        if (!participant[Participants.active]) {
            conflict("${participant[Participants.firstName]} ${participant[Participants.lastName]} kaydı arşivlenmiş; yeni kayıt eklenemez", "participant_archived")
        }
    }

    /** [requireParticipant] + [requireActive]: yazma işlemleri için. */
    fun requireActiveParticipant(ctx: UserContext, participantId: UUID): ResultRow =
        requireParticipant(ctx, participantId).also(::requireActive)

    /**
     * Kaydı değiştirebilir mi? Müdür ve öğretmen kurumun kaydını (başkasının girdiği dahil) düzeltebilir; veli ve
     * paket personeli yalnızca kendi girdiğini.
     */
    fun requireAuthorOrClassroom(user: UserPrincipal, authorId: UUID) {
        if (user.role !in AccessRules.CLASSROOM && authorId != user.userId) forbidden("Bu kaydı yalnızca oluşturan kişi ya da sınıf personeli değiştirebilir")
    }

    /**
     * KVKK: sağlık verisi (ilaç, aşı) işlenmeden önce velinin güncel sağlık açık rızası olmalı.
     * Rıza yoksa 409 `health_consent_missing`; istemci veliyi rıza ekranına yönlendirir.
     */
    fun requireHealthConsent(orgId: UUID, participantId: UUID, participantName: String) {
        if (Policy.healthConsent(orgId, listOf(participantId))[participantId] != true) {
            throw ApiException(
                io.ktor.http.HttpStatusCode.Conflict, "health_consent_missing",
                "$participantName için sağlık verisi açık rızası yok. Veli, Ayarlar › KVKK bölümünden rıza verebilir.",
            )
        }
    }

    fun isGuardianOf(user: UserPrincipal, participantId: UUID): Boolean =
        !Guardianships.selectAll()
            .where { (Guardianships.userId eq user.userId) and (Guardianships.participantId eq participantId) }
            .empty()

    fun organizationTimezone(orgId: UUID): String =
        Organizations.select(Organizations.timezone).where { Organizations.id eq orgId }.single()[Organizations.timezone]

    /** Bir çocuğun açık hesaplı velileri (bildirim göndermek için). */
    fun guardianIdsOf(participantIds: Collection<UUID>): Set<UUID> =
        if (participantIds.isEmpty()) emptySet()
        else Guardianships.join(Users, JoinType.INNER, Guardianships.userId, Users.id).select(Guardianships.userId)
            .where { (Guardianships.participantId inList participantIds) and (Users.active eq true) }
            .map { it[Guardianships.userId] }.toSet()

    /** Bir grubun sistemden çıkarılmamış öğretmenleri (veli bildirimlerini personele iletmek için). */
    fun teacherIdsOf(groupId: UUID): Set<UUID> =
        StaffGroups.join(Users, JoinType.INNER, StaffGroups.userId, Users.id).select(Users.id)
            .where { (StaffGroups.groupId eq groupId) and (Users.role eq Role.TEACHER.name) and (Users.active eq true) }
            .map { it[Users.id] }.toSet()
}
