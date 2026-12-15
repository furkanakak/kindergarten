package app.kres.server.core

import app.kres.server.db.*
import kotlinx.datetime.Instant
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNotNull
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import org.jetbrains.exposed.sql.SqlExpressionBuilder.neq
import org.slf4j.LoggerFactory
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

/**
 * Saatlik bakım: yarım kalan işlerin ve saklama süresi dolan kayıtların temizliği.
 *
 * - Yüklemesi tamamlanmayan medya (24 saat): kayıt ve depodaki dosya silinir; kimse görmez ama yer kaplar.
 * - Süresi dolan ya da kapatılan oturumlar (30 gün sonra): token zaten geçersizdir; satır gereksizdir.
 * - Kullanılmış ya da süresi dolmuş şifre linkleri (30 gün sonra).
 * - Uygulama içi bildirimler (365 gün sonra): bildirim kutusu bir yıldan eskisini göstermez.
 * - Ön kayıt başvuruları: karara bağlananlar 180 gün, bekleyenler 365 gün sonra (çocuk kaydı açıldıysa veri artık
 *   orada; reddedilen adayın verisi gereğinden uzun tutulmaz).
 *
 * KVKK: kişisel veri gerektiği süre kadar saklanır. Süreler burada, tek yerde durur.
 */
class MaintenanceJob(private val s: Services) {
    private val log = LoggerFactory.getLogger(MaintenanceJob::class.java)

    data class Report(
        val abandonedUploads: Int, val sessions: Int, val passwordTokens: Int, val notifications: Int,
        val preRegistrations: Int = 0, val syncOps: Int = 0, val deletedParticipants: Int = 0,
    )

    suspend fun runOnce(now: Instant = s.clock.now()): Report {
        val abandonedMedia = dbQuery {
            Media.select(Media.id, Media.storageKey)
                .where { (Media.status eq "PENDING") and (Media.createdAt less now - UPLOAD_TTL) }
                .associate { it[Media.id] to it[Media.storageKey] }
        }
        val abandonedDocuments = dbQuery {
            Documents.select(Documents.id, Documents.storageKey)
                .where { (Documents.status eq "PENDING") and (Documents.createdAt less now - UPLOAD_TTL) }
                .associate { it[Documents.id] to it[Documents.storageKey] }
        }
        // Önce dosya, sonra kayıt: dosya silinemezse kayıt kalır ve bir sonraki turda yeniden denenir.
        val removedMedia = abandonedMedia.filter { (_, key) -> runCatching { s.storage.delete(key) }.isSuccess }.keys
        if (removedMedia.isNotEmpty()) dbQuery { Media.deleteWhere { (Media.id inList removedMedia) and (Media.status eq "PENDING") } }
        // Yayınlanmadan bırakılan gönderiler: dosyaları yukarıda silindi; boş kalan gönderi kaydı da gider.
        dbQuery {
            Posts.deleteWhere {
                (Posts.status eq "PENDING") and (Posts.createdAt less now - UPLOAD_TTL) and
                    notExists(Media.select(Media.id).where { Media.postId eq Posts.id })
            }
        }
        val abandonedImages = dbQuery {
            ImageUploads.select(ImageUploads.id, ImageUploads.storageKey)
                .where { ImageUploads.createdAt less now - UPLOAD_TTL }
                .associate { it[ImageUploads.id] to it[ImageUploads.storageKey] }
        }
        val removedImages = abandonedImages.filter { (_, key) -> runCatching { s.storage.delete(key) }.isSuccess }.keys
        if (removedImages.isNotEmpty()) dbQuery { ImageUploads.deleteWhere { ImageUploads.id inList removedImages } }
        val removedDocuments = abandonedDocuments.filter { (_, key) -> runCatching { s.storage.delete(key) }.isSuccess }.keys
        if (removedDocuments.isNotEmpty()) dbQuery { Documents.deleteWhere { (Documents.id inList removedDocuments) and (Documents.status eq "PENDING") } }

        val purgedParticipants = purgeDeletedParticipants(now)

        val report = dbQuery {
            Report(
                deletedParticipants = purgedParticipants,
                abandonedUploads = removedMedia.size + removedDocuments.size + removedImages.size,
                sessions = AuthSessions.deleteWhere {
                    (AuthSessions.expiresAt less now - SESSION_RETENTION) or (AuthSessions.revokedAt less now - SESSION_RETENTION)
                },
                passwordTokens = PasswordTokens.deleteWhere { PasswordTokens.expiresAt less now - SESSION_RETENTION },
                notifications = Notifications.deleteWhere { Notifications.createdAt less now - NOTIFICATION_RETENTION },
                // Uygulanmış çevrimdışı işlem kimlikleri: cihazın kuyruğu bundan çok önce boşalmış olur.
                syncOps = SyncOps.deleteWhere { SyncOps.appliedAt less now - SYNC_OP_RETENTION },
                preRegistrations = PreRegistrations.deleteWhere {
                    ((PreRegistrations.status neq "PENDING") and (PreRegistrations.decidedAt less now - PRE_REGISTRATION_DECIDED_RETENTION)) or
                        ((PreRegistrations.status eq "PENDING") and (PreRegistrations.createdAt less now - PRE_REGISTRATION_PENDING_RETENTION))
                },
            )
        }
        if (report != Report(0, 0, 0, 0)) log.info("Bakım: {}", report)
        return report
    }

    /**
     * Müdürün sildiği ve geri alma süresi geçen çocukları kalıcı siler. Bağlı kayıtlar (yoklama, rapor, aidat, ilaç,
     * konuşma, işlem kaydı) ON DELETE CASCADE ile gider; dosyalar önce silinir, silinemezse kayıt bir sonraki tura kalır.
     */
    private suspend fun purgeDeletedParticipants(now: Instant): Int {
        val due = dbQuery {
            Participants.select(Participants.id, Participants.photoKey)
                .where { Participants.deletedAt less now - PARTICIPANT_RESTORE_WINDOW }
                .associate { it[Participants.id] to it[Participants.photoKey] }
        }
        if (due.isEmpty()) return 0
        val files = dbQuery {
            due.mapValues { (id, photo) ->
                listOfNotNull(photo) + Documents.select(Documents.storageKey).where { Documents.participantId eq id }.map { it[Documents.storageKey] } +
                    app.kres.server.features.HomeworkData.proofKeysOf(id)
            }
        }
        val cleared = files.filter { (_, keys) -> keys.all { key -> runCatching { s.storage.delete(key) }.isSuccess } }.keys
        if (cleared.isEmpty()) return 0
        return dbQuery { Participants.deleteWhere { (Participants.id inList cleared) and Participants.deletedAt.isNotNull() } }
    }

    companion object {
        /** Silinen çocuk kaydı bu süre içinde geri alınabilir; sonra kalıcı silinir. */
        val PARTICIPANT_RESTORE_WINDOW = 30.days
        val UPLOAD_TTL = 24.hours
        val SYNC_OP_RETENTION = 30.days
        val SESSION_RETENTION = 30.days
        val NOTIFICATION_RETENTION = 365.days
        val PRE_REGISTRATION_DECIDED_RETENTION = 180.days
        val PRE_REGISTRATION_PENDING_RETENTION = 365.days
    }
}
