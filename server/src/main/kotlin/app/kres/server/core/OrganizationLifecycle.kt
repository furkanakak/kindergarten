package app.kres.server.core

import app.kres.server.db.*
import app.kres.server.notify.EmailMessage
import app.kres.server.notify.Emails
import app.kres.server.storage.StorageKeys
import app.kres.shared.model.DeletionMode
import app.kres.shared.model.LifecycleRules as Rules
import app.kres.shared.model.OrganizationStatus
import app.kres.shared.model.PlatformRole
import app.kres.shared.model.Role
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import java.util.UUID
import kotlin.time.Duration.Companion.days

/**
 * Kurumun kapanış ve silinme adımları. Deneme bitişi ve zamanlı silme [LifecycleJob] ile otomatik,
 * kapatma / geri açma / hemen silme Platform Yönetimi'nden elle yapılır. Her adım değişiklik kaydına düşer;
 * kalıcı silme ayrıca KVKK silme kaydına ([OrganizationDeletions]) yazılır.
 */
object OrganizationLifecycle {
    /** Platform yöneticisi kimliği ve adı; sistem işlemlerinde [SYSTEM]. */
    data class Actor(val id: UUID?, val name: String)

    val SYSTEM = Actor(null, PlatformAudit.SYSTEM_NAME)

    /** Kurumu kapatır: giriş kapanır (yalnızca yönetici dışa aktarma için girebilir), 30 günlük bekleme başlar. */
    fun close(s: Services, orgId: UUID, reason: String, actor: Actor) {
        val text = reason.trim()
        ensure(text.isNotEmpty()) { "Kapatma nedeni gerekli" }
        ensure(text.length <= 500) { "Kapatma nedeni en çok 500 karakter olabilir" }
        val org = organization(orgId)
        if (org[Organizations.status] == OrganizationStatus.CANCELLED.name) conflict("Kurum zaten kapatılmış", "already_closed")
        val now = s.clock.now()
        val due = now + Rules.GRACE_DAYS.days
        Organizations.update({ Organizations.id eq orgId }) {
            it[status] = OrganizationStatus.CANCELLED.name
            it[closedAt] = now
            it[closedReason] = text
            it[deletionDueAt] = due
        }
        // Açık oturumlar hemen kapanır; yönetici yeniden girince yalnızca dışa aktarma ekranını görür.
        Sessions.revokeAllForOrganization(orgId, now)
        PlatformAudit.record(now, actor.id, "organization.close", orgId, "Kurum kapatıldı ($text). Veriler ${Rules.GRACE_DAYS} gün sonra silinecek")
        s.mail.enqueueAll(organizationAdminEmails(orgId).map { Emails.closedForOrganization(it, org[Organizations.name], due) })
    }

    /** Bekleme süresindeki kurumu geri açar (aktif). */
    fun reopen(s: Services, orgId: UUID, actor: Actor) {
        val org = organization(orgId)
        if (org[Organizations.status] != OrganizationStatus.CANCELLED.name) conflict("Kurum kapatılmış değil", "not_closed")
        Organizations.update({ Organizations.id eq orgId }) {
            it[status] = OrganizationStatus.ACTIVE.name
            it[closedAt] = null
            it[closedReason] = null
            it[deletionDueAt] = null
        }
        PlatformAudit.record(s.clock.now(), actor.id, "organization.reopen", orgId, "Kapatılan kurum geri açıldı (aktif)")
    }

    /** Hemen silmeden önceki denetim: kurum adı aynen yazılmalı. Bir `dbQuery` içinden çağrılır. */
    fun checkDeleteConfirmation(orgId: UUID, confirmName: String) {
        val name = organization(orgId)[Organizations.name]
        if (confirmName.trim() != name) badRequest("Onay için kurumun adını aynen yazın: $name", "confirm_mismatch")
    }

    /**
     * Kurumu kalıcı siler: önce depolamadaki bütün dosyaları (`org/{kurum}/`), sonra veritabanındaki bütün
     * kayıtları (kurum satırına bağlı tablolar ON DELETE CASCADE). Platformun ödeme takibi kayıtları kalır, kurum
     * bağı boşalır. Silme kaydı ve değişiklik kaydı yazılır.
     *
     * Silme kaydı en başta yazılır ve silmeyi "üstlenir" (kurum başına tek kayıt): aynı anda çalışan ikinci bir
     * sunucu ya da yarıda kesilen bir tur dosya ve satırları yine siler (işlem tekrarlanabilir), ama kaydı, değişiklik
     * kaydını ve e-postaları yinelemez. Kurum yoksa ya da silmeyi başkası üstlendiyse null.
     */
    suspend fun purge(s: Services, orgId: UUID, mode: DeletionMode, actor: Actor): DeletionRecord? {
        val now = s.clock.now()
        val claim = dbQuery {
            val snapshot = snapshot(orgId) ?: return@dbQuery null
            val claimed = OrganizationDeletions.insertIgnore {
                it[id] = UUID.randomUUID()
                it[OrganizationDeletions.orgId] = orgId
                it[orgName] = snapshot.name
                it[OrganizationDeletions.mode] = mode.name
                it[closedAt] = snapshot.closedAt
                it[closedReason] = snapshot.closedReason
                it[deletedBy] = actor.id
                it[deletedByName] = actor.name
                it[deletedAt] = now
                it[summary] = snapshot.summary(files = null)
            }.insertedCount == 1
            // Üstlenen tur dosyaları kayıt işlenmeden siler: aynı anda gelen ikinci tur, benzersiz indekste bu işlemin
            // bitmesini bekler ve dosyaları ondan önce silip sayımı eksiltemez (özet "dosya: 0" kalıyordu). Yarıda
            // kesilirse kayıt da geri alınır, sonraki tur yeniden üstlenir.
            val files = if (claimed) s.storage.deletePrefix(StorageKeys.organizationPrefix(orgId.toString())) else null
            Triple(snapshot, claimed, files)
        } ?: return null
        val (snapshot, claimed, claimedFiles) = claim
        val files = claimedFiles ?: s.storage.deletePrefix(StorageKeys.organizationPrefix(orgId.toString()))
        val summary = snapshot.summary(files)
        val platformAdmins = dbQuery {
            if (claimed) {
                OrganizationDeletions.update({ OrganizationDeletions.orgId eq orgId }) { it[OrganizationDeletions.summary] = summary }
                // Kurum satırı silinince kaydın kurum bağı boşalır; adı kayıtta kalır.
                PlatformAudit.record(now, actor.id, "organization.delete", orgId, "Kurum kalıcı silindi (${mode.title}; $summary)", knownOrgName = snapshot.name)
            }
            val accountIds = Users.select(Users.accountId).where { Users.orgId eq orgId }.map { it[Users.accountId] }.distinct()
            Organizations.deleteWhere { Organizations.id eq orgId }
            // Yalnızca bu kurumda olan kişilerin hesapları (ad, e-posta, telefon, şifre özeti) de silinir; başka
            // kurumda üyeliği süren hesaplar kalır.
            accountIds.chunked(1000).forEach { chunk ->
                Accounts.deleteWhere {
                    (Accounts.id inList chunk) and notExists(Users.select(Users.id).where { Users.accountId eq Accounts.id })
                }
            }
            if (claimed) platformAdminEmails() else null
        } ?: return null
        s.mail.enqueueAll(platformAdmins.map { Emails.deleted(it, snapshot.name, summary) })
        return dbQuery { deletionRecord(orgId) }
    }

    /** KVKK silme kaydı. */
    fun deletionRecord(orgId: UUID): DeletionRecord? =
        OrganizationDeletions.selectAll().where { OrganizationDeletions.orgId eq orgId }.singleOrNull()?.let(::deletionRecord)

    fun deletionRecord(row: ResultRow) = DeletionRecord(
        id = row[OrganizationDeletions.id],
        orgId = row[OrganizationDeletions.orgId],
        orgName = row[OrganizationDeletions.orgName],
        mode = DeletionMode.valueOf(row[OrganizationDeletions.mode]),
        closedAt = row[OrganizationDeletions.closedAt],
        closedReason = row[OrganizationDeletions.closedReason],
        deletedBy = row[OrganizationDeletions.deletedByName],
        deletedAt = row[OrganizationDeletions.deletedAt],
        summary = row[OrganizationDeletions.summary],
    )

    data class DeletionRecord(
        val id: UUID, val orgId: UUID, val orgName: String, val mode: DeletionMode,
        val closedAt: Instant?, val closedReason: String?, val deletedBy: String, val deletedAt: Instant, val summary: String,
    )

    private data class Snapshot(val name: String, val closedAt: Instant?, val closedReason: String?, val participants: Long, val users: Long, val media: Long) {
        fun summary(files: Int?) = "çocuk: $participants, kullanıcı: $users, medya kaydı: $media, dosya: ${files ?: "siliniyor"}"
    }

    private fun snapshot(orgId: UUID): Snapshot? {
        val org = Organizations.selectAll().where { Organizations.id eq orgId }.singleOrNull() ?: return null
        return Snapshot(
            name = org[Organizations.name],
            closedAt = org[Organizations.closedAt],
            closedReason = org[Organizations.closedReason],
            participants = Participants.selectAll().where { Participants.orgId eq orgId }.count(),
            users = Users.selectAll().where { Users.orgId eq orgId }.count(),
            media = Media.selectAll().where { Media.orgId eq orgId }.count(),
        )
    }

    private fun organization(orgId: UUID): ResultRow =
        Organizations.selectAll().where { Organizations.id eq orgId }.singleOrNull() ?: notFound("Kurum bulunamadı")

    /** Kurum yöneticilerinin e-postaları (etkin ve e-postası olanlar). */
    fun organizationAdminEmails(orgId: UUID): List<String> =
        Users.select(Users.email).where { (Users.orgId eq orgId) and (Users.role eq Role.ADMIN.name) and (Users.active eq true) }
            .mapNotNull { it[Users.email] }

    /** Platform yöneticilerinin e-postaları. */
    fun platformAdminEmails(): List<String> =
        PlatformUsers.select(PlatformUsers.email).where { (PlatformUsers.role eq PlatformRole.ADMIN.name) and (PlatformUsers.active eq true) }
            .map { it[PlatformUsers.email] }
}

/**
 * Saatte bir çalışan yaşam döngüsü işi. Aynı uyarı iki kez gitmez ([OrganizationNotices]); iş yarıda kesilse de
 * bir sonraki turda kaldığı yerden devam eder.
 *
 * 1. Denemesi [Rules.TRIAL_WARNING_DAYS] gün içinde bitecek kurumlara ve platform yöneticilerine uyarı.
 * 2. Denemesi biten kurum pasife düşer (veri korunur, giriş kapanır).
 * 3. Kalıcı silinmesine [Rules.DELETION_WARNING_DAYS] gün kalan kurum için platform yöneticilerine uyarı.
 * 4. Bekleme süresi dolan kurum kalıcı silinir.
 */
class LifecycleJob(private val s: Services) {
    data class Report(val trialWarnings: Int, val trialsExpired: Int, val deletionWarnings: Int, val deleted: Int)

    /**
     * [only] verilirse yalnızca o kurumlara bakılır (elle tek kurum için çalıştırma ve testler); yoksa hepsine.
     */
    suspend fun runOnce(now: Instant = s.clock.now(), only: Collection<UUID>? = null): Report {
        val today = now.toLocalDateTime(TZ).date
        val scope: Op<Boolean> = if (only == null) Op.TRUE else (Organizations.id inList only)
        val trialWarnings = dbQuery { warnTrials(now, today, scope) }
        val expired = dbQuery { expireTrials(now, today, scope) }
        val deletionWarnings = dbQuery { warnDeletions(now, scope) }
        val due = dbQuery {
            Organizations.select(Organizations.id)
                .where { scope and (Organizations.status eq OrganizationStatus.CANCELLED.name) and (Organizations.deletionDueAt lessEq now) }
                .map { it[Organizations.id] }
        }
        val deleted = due.count { OrganizationLifecycle.purge(s, it, DeletionMode.SCHEDULED, OrganizationLifecycle.SYSTEM) != null }
        return Report(trialWarnings, expired, deletionWarnings, deleted)
    }

    private fun warnTrials(now: Instant, today: LocalDate, scope: Op<Boolean>): Int {
        val until = today.plus(Rules.TRIAL_WARNING_DAYS, DateTimeUnit.DAY)
        val rows = Organizations.selectAll().where {
            scope and (Organizations.status eq OrganizationStatus.TRIAL.name) and
                (Organizations.trialEndsAt greaterEq today) and (Organizations.trialEndsAt lessEq until)
        }.toList()
        val platform = OrganizationLifecycle.platformAdminEmails()
        return rows.count { org ->
            val orgId = org[Organizations.id]
            val endsOn = org[Organizations.trialEndsAt]!!
            sendOnce(orgId, "trial_warning", endsOn.toString(), now) {
                val name = org[Organizations.name]
                OrganizationLifecycle.organizationAdminEmails(orgId).map { Emails.trialEndingForOrganization(it, name, endsOn) } +
                    platform.map { Emails.trialEndingForPlatform(it, name, endsOn) }
            }
        }
    }

    private fun expireTrials(now: Instant, today: LocalDate, scope: Op<Boolean>): Int {
        val rows = Organizations.selectAll().where {
            scope and (Organizations.status eq OrganizationStatus.TRIAL.name) and (Organizations.trialEndsAt less today)
        }.toList()
        val platform = OrganizationLifecycle.platformAdminEmails()
        rows.forEach { org ->
            val orgId = org[Organizations.id]
            Organizations.update({ Organizations.id eq orgId }) { it[status] = OrganizationStatus.SUSPENDED.name }
            Sessions.revokeAllForOrganization(orgId, now)
            PlatformAudit.record(now, null, "organization.trial_expired", orgId, "Deneme süresi bitti (${org[Organizations.trialEndsAt]}); kurum pasife alındı")
            val name = org[Organizations.name]
            s.mail.enqueueAll((OrganizationLifecycle.organizationAdminEmails(orgId) + platform).map { Emails.trialExpired(it, name) })
        }
        return rows.size
    }

    private fun warnDeletions(now: Instant, scope: Op<Boolean>): Int {
        val rows = Organizations.selectAll().where {
            scope and (Organizations.status eq OrganizationStatus.CANCELLED.name) and
                (Organizations.deletionDueAt greater now) and (Organizations.deletionDueAt lessEq now + Rules.DELETION_WARNING_DAYS.days)
        }.toList()
        val platform = OrganizationLifecycle.platformAdminEmails()
        return rows.count { org ->
            val due = org[Organizations.deletionDueAt]!!
            sendOnce(org[Organizations.id], "deletion_warning", due.toString(), now) {
                platform.map { Emails.deletionSoon(it, org[Organizations.name], due) }
            }
        }
    }

    /** Uyarı daha önce gönderilmediyse kaydeder ve gönderir; gönderildiyse false. */
    private fun sendOnce(orgId: UUID, kind: String, ref: String, now: Instant, messages: () -> List<EmailMessage>): Boolean {
        val inserted = OrganizationNotices.insertIgnore {
            it[OrganizationNotices.orgId] = orgId
            it[OrganizationNotices.kind] = kind
            it[OrganizationNotices.ref] = ref
            it[sentAt] = now
        }.insertedCount
        if (inserted == 0) return false
        s.mail.enqueueAll(messages())
        return true
    }

    private companion object {
        val TZ = TimeZone.of("Europe/Istanbul")
    }
}
