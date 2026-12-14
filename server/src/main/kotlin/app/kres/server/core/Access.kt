package app.kres.server.core

import app.kres.server.auth.UserPrincipal
import app.kres.server.db.*
import app.kres.shared.model.Role
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.selectAll
import java.util.UUID

/**
 * Veri düzeyi yetki kuralları. Tümü sunucuda uygulanır; istemciye güvenilmez.
 *
 * - Yönetici: kurumundaki her şey.
 * - Personel (muhasebe, sekreter): kurumdaki tüm gruplar; ama hangi uç noktaları çağırabileceğini
 *   sözleşmedeki rol ve izinler sınırlar (ör. günlük rapor ve fotoğraflar sınıf personeline açıktır).
 * - Öğretmen / servis görevlisi: yalnızca atandığı gruplar ve o gruplardaki çocuklar.
 * - Veli: yalnızca kendi çocukları (fotoğraf dahil: yalnızca çocuğunun etiketli olduğu medya).
 *
 * Bu fonksiyonlar bir `dbQuery` içinden çağrılır.
 */
object Access {

    fun groupIds(user: UserPrincipal): Set<UUID> = when (user.role) {
        Role.ADMIN, Role.STAFF -> Groups.select(Groups.id).where { Groups.orgId eq user.orgId }.map { it[Groups.id] }.toSet()
        Role.TEACHER, Role.DRIVER -> StaffGroups.select(StaffGroups.groupId).where { StaffGroups.userId eq user.userId }
            .map { it[StaffGroups.groupId] }.toSet()
        // Veli yalnızca okulda kaydı süren (arşivlenmemiş) çocuklarının sınıflarını görür: ayrılan çocuğun
        // eski sınıfının yeni duyuru, etkinlik ve anketleri veliye gitmez. Çocuğun kendi geçmişi açık kalır.
        Role.GUARDIAN -> {
            val children = childIds(user)
            if (children.isEmpty()) emptySet()
            else Participants.select(Participants.groupId).where { (Participants.id inList children) and (Participants.active eq true) }
                .map { it[Participants.groupId] }.toSet()
        }
    }

    fun childIds(user: UserPrincipal): Set<UUID> =
        Guardianships.select(Guardianships.participantId).where { Guardianships.userId eq user.userId }
            .map { it[Guardianships.participantId] }.toSet()

    /** Personelin bir grup üzerinde çalışma yetkisi. Veliye her zaman kapalı. */
    fun requireStaffGroup(user: UserPrincipal, groupId: UUID): ResultRow {
        val group = Groups.selectAll().where { (Groups.id eq groupId) and (Groups.orgId eq user.orgId) }.singleOrNull()
            ?: notFound("Grup bulunamadı")
        when (user.role) {
            Role.ADMIN, Role.STAFF -> Unit
            Role.TEACHER, Role.DRIVER -> if (groupId !in groupIds(user)) forbidden("Bu sınıfa erişiminiz yok")
            Role.GUARDIAN -> forbidden()
        }
        return group
    }

    /** Okuma yetkisi: velinin çocuğu ya da personelin grubundaki çocuk. */
    fun requireParticipant(user: UserPrincipal, participantId: UUID): ResultRow {
        val row = Participants.selectAll()
            .where { (Participants.id eq participantId) and (Participants.orgId eq user.orgId) }
            .singleOrNull() ?: notFound("Çocuk bulunamadı")
        val allowed = when (user.role) {
            Role.ADMIN, Role.STAFF -> true
            Role.TEACHER, Role.DRIVER -> row[Participants.groupId] in groupIds(user)
            Role.GUARDIAN -> isGuardianOf(user, participantId)
        }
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
    fun requireActiveParticipant(user: UserPrincipal, participantId: UUID): ResultRow =
        requireParticipant(user, participantId).also(::requireActive)

    /**
     * Bir kaydı düzeltme / silme yetkisi: kaydı oluşturan kişi ya da kurum yöneticisi.
     * Öğretmen başka öğretmenin duyurusunu, veli başka velinin girdiği ilacı değiştiremez.
     */
    fun requireAuthorOrAdmin(user: UserPrincipal, authorId: UUID) {
        if (!user.isAdmin && authorId != user.userId) forbidden("Bu kaydı yalnızca oluşturan kişi ya da yönetici değiştirebilir")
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
