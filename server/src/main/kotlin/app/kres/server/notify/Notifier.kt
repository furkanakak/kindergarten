package app.kres.server.notify

import app.kres.server.db.Organizations
import app.kres.shared.model.Role
import app.kres.server.core.Policy
import app.kres.server.core.AppClock
import app.kres.server.db.DeviceTokens
import app.kres.server.db.Users
import app.kres.server.db.NotificationPreferences
import app.kres.server.db.Notifications
import app.kres.server.db.dbQuery
import app.kres.shared.model.NotificationType
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.sql.batchInsert
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.SqlExpressionBuilder.neq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.selectAll
import org.slf4j.LoggerFactory
import java.util.UUID

/** [platform]: cihazın kaydettiği platform (android, ios, desktop, web); sağlayıcı seçimi için. */
data class PushMessage(val token: String, val title: String, val body: String, val data: Map<String, String>, val platform: String = "android")

/** Anlık bildirim sağlayıcısı. Dönüş: artık geçersiz olan cihaz token'ları (silinir). */
interface PushSender {
    suspend fun send(messages: List<PushMessage>): Set<String>
}

/** Yerel geliştirme: bildirimi günlüğe yazar. Uygulama içi bildirim kutusu yine dolar. */
class LogPushSender : PushSender {
    private val log = LoggerFactory.getLogger("push")
    override suspend fun send(messages: List<PushMessage>): Set<String> {
        messages.forEach { log.info("[push → {}] {}: {}", it.token.take(12), it.title, it.body) }
        return emptySet()
    }
}

/**
 * Bildirimlerin tek çıkış noktası: önce uygulama içi bildirim kutusuna yazar (her zaman görünür),
 * sonra kayıtlı cihazlara anlık bildirim gönderir. Asıl işlem tamamlandıktan SONRA çağrılmalıdır.
 *
 * Bildirim tek yönlüdür: kurum gönderir, veli alır. Kurum tarafının (müdür, öğretmen, bütün personel) bildirim
 * alanı yoktur; alıcılar arasındaki personel üyelikleri burada elenir. Aynı hesabın veli üyeliği bildirimini alır.
 * Tek istisna [NotificationType.toStaff] türleridir (Platform Yönetimi'nin kurum yöneticisine mesajı): personele yalnızca
 * anlık bildirim gider, bildirim kutusuna yazılmaz (personelin kutusu yok).
 */
class Notifier(private val push: PushSender, private val clock: AppClock) {
    private val log = LoggerFactory.getLogger(Notifier::class.java)
    private val dataSerializer = MapSerializer(String.serializer(), String.serializer())

    /** Bildirim türleri ve taşıdıkları veri anahtarları sözleşmededir (bkz. [NotificationType]). */
    suspend fun notify(userIds: Collection<UUID>, type: NotificationType, title: String, body: String, data: Map<String, String> = emptyMap()) {
        val missing = type.dataKeys - data.keys
        check(missing.isEmpty()) { "${type.wire} bildirimi şu anahtarları taşımalı: $missing" }
        if (userIds.isEmpty()) return
        val now = clock.now()
        val tokens = dbQuery {
            val recipients = guardiansAmong(userIds.toSet())
            val staff = if (type.toStaff) activeStaffAmong(userIds.toSet()) else emptySet()
            if (recipients.isEmpty() && staff.isEmpty()) return@dbQuery emptyList()
            if (recipients.isNotEmpty()) Notifications.batchInsert(recipients) { userId ->
                this[Notifications.id] = UUID.randomUUID()
                this[Notifications.userId] = userId
                this[Notifications.type] = type.wire
                this[Notifications.title] = title
                this[Notifications.body] = body
                this[Notifications.data] = Json.encodeToString(dataSerializer, data)
                this[Notifications.createdAt] = now
            }
            // Bu kategoride anlık bildirimi kapatanların telefonuna gönderilmez (kutuya yine yazıldı).
            val muted = NotificationPreferences.selectAll()
                .where { (NotificationPreferences.userId inList (recipients + staff)) and (NotificationPreferences.category eq type.category.name) and (NotificationPreferences.push eq false) }
                .map { it[NotificationPreferences.userId] }.toSet()
            val pushTo = (recipients + staff) - muted
            if (pushTo.isEmpty()) emptyList()
            else {
                // Cihaz hesabındır: kişinin bütün kurumlarındaki bildirimleri alır. Kapalı üyeliğe anlık bildirim gitmez.
                // Yükteki "membershipId", uygulamanın bildirime dokununca doğru bağlama geçmesi içindir.
                // Askıya alınmış ya da kapatılmış kurumun bildirimi de gitmez (çok kurumlu hesabın cihazı açık kalır).
                DeviceTokens.join(Users, JoinType.INNER, DeviceTokens.accountId, Users.accountId)
                    .join(Organizations, JoinType.INNER, Users.orgId, Organizations.id)
                    .select(DeviceTokens.token, DeviceTokens.platform, Users.id, Users.role, Organizations.status)
                    .where { (Users.id inList pushTo) and (Users.active eq true) }
                    .filter { Policy.isOrganizationOpen(it[Organizations.status], Role.valueOf(it[Users.role])) }
                    .map { Triple(it[DeviceTokens.token], it[DeviceTokens.platform], it[Users.id]) }
                    .distinctBy { it.first }
            }
        }
        if (tokens.isEmpty()) return
        try {
            val invalid = push.send(tokens.map { (token, platform, membership) ->
                PushMessage(token, title, body, data + ("type" to type.wire) + ("membershipId" to membership.toString()), platform)
            })
            if (invalid.isNotEmpty()) dbQuery { DeviceTokens.deleteWhere { token inList invalid } }
        } catch (e: Exception) {
            // Anlık bildirim düşse bile uygulama içi bildirim kaydedildi; işlemi bozmayalım.
            log.warn("Anlık bildirim gönderilemedi: {}", e.message)
        }
    }

    /** Yalnızca veli üyelikleri bildirim alır. */
    private fun guardiansAmong(userIds: Set<UUID>): Set<UUID> =
        if (userIds.isEmpty()) emptySet()
        else Users.select(Users.id).where { (Users.id inList userIds) and (Users.role eq Role.GUARDIAN.name) }
            .map { it[Users.id] }.toSet()

    /** Hesabı açık personel üyelikleri (yalnızca [NotificationType.toStaff] türlerinde). */
    private fun activeStaffAmong(userIds: Set<UUID>): Set<UUID> =
        if (userIds.isEmpty()) emptySet()
        else Users.select(Users.id).where { (Users.id inList userIds) and (Users.role neq Role.GUARDIAN.name) and (Users.active eq true) }
            .map { it[Users.id] }.toSet()

    fun decodeData(raw: String): Map<String, String> =
        runCatching { Json.decodeFromString(dataSerializer, raw) }.getOrDefault(emptyMap())
}
