package app.kres.server.features

import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNotNull
import java.util.UUID

/**
 * Bildirim merkezi: uygulama içi bildirim kutusu (sayfalı, kategorili), okunmamış sayısı, silme ve
 * kategori başına anlık bildirim tercihi. Anlık bildirim kaçsa ya da kapatılsa bile her şey kutuda görünür.
 */
fun ApiRegistry.notificationsFeature(s: Services) {

    handle(Api.notifications) {
        val limit = query("limit")?.let { it.toIntOrNull() ?: badRequest("limit sayı olmalı") } ?: DEFAULT_PAGE
        ensure(limit in 1..MAX_PAGE) { "limit 1-$MAX_PAGE arasında olmalı" }
        val category = query("category")?.let { v -> NotificationCategory.entries.find { it.name == v } ?: badRequest("Bilinmeyen kategori: $v") }
        val unreadOnly = query("unread")?.let { it.toBooleanStrictOrNull() ?: badRequest("unread true ya da false olmalı") } ?: false
        dbQuery {
            // Sayfa sınırı: verilen bildirimden (aynı kullanıcının) daha eskiler; eşit zamanlılar id ile ayrılır.
            val cursor = queryId("before")?.let { id ->
                Notifications.select(Notifications.createdAt)
                    .where { (Notifications.id eq id) and (Notifications.userId eq user.userId) }
                    .singleOrNull()?.get(Notifications.createdAt)?.let { it to id } ?: badRequest("before bulunamadı")
            }
            Notifications.selectAll()
                .where {
                    var op = Notifications.userId eq user.userId
                    if (category != null) op = op and (Notifications.type inList NotificationInbox.wiresOf(category))
                    if (unreadOnly) op = op and Notifications.readAt.isNull()
                    if (cursor != null) {
                        val (at, id) = cursor
                        op = op and ((Notifications.createdAt less at) or ((Notifications.createdAt eq at) and (Notifications.id less id)))
                    }
                    op
                }
                .orderBy(Notifications.createdAt to SortOrder.DESC, Notifications.id to SortOrder.DESC)
                .limit(limit)
                .map {
                    NotificationDto(
                        id = it[Notifications.id].toString(),
                        type = it[Notifications.type],
                        title = it[Notifications.title],
                        body = it[Notifications.body],
                        createdAt = it[Notifications.createdAt],
                        readAt = it[Notifications.readAt],
                        data = s.notifier.decodeData(it[Notifications.data]),
                        category = NotificationType.fromWire(it[Notifications.type])?.category,
                    )
                }
        }
    }

    handle(Api.notificationSummary) {
        dbQuery {
            val count = Notifications.id.count()
            val byType = Notifications.select(Notifications.type, count)
                .where { (Notifications.userId eq user.userId) and Notifications.readAt.isNull() }
                .groupBy(Notifications.type)
                .associate { it[Notifications.type] to it[count].toInt() }
            val byCategory = NotificationCategory.entries.map { category ->
                NotificationCategoryCountDto(category, NotificationInbox.wiresOf(category).sumOf { byType[it] ?: 0 })
            }
            NotificationSummaryDto(unread = byType.values.sum(), byCategory = byCategory)
        }
    }

    handle(Api.markNotificationsRead) {
        val req = body
        dbQuery {
            val ids = req.ids.map { parseUuid(it, "id") }
            Notifications.update({
                val mine = (Notifications.userId eq user.userId) and Notifications.readAt.isNull()
                if (req.all) mine else mine and (Notifications.id inList ids)
            }) { it[readAt] = s.clock.now() }
        }
        OkResponse()
    }

    handle(Api.deleteNotification) {
        val id = pathId("notificationId")
        dbQuery {
            val deleted = Notifications.deleteWhere { (Notifications.id eq id) and (userId eq user.userId) }
            if (deleted == 0) notFound("Bildirim bulunamadı")
        }
        OkResponse()
    }

    handle(Api.clearNotifications) {
        dbQuery { Notifications.deleteWhere { (userId eq user.userId) and readAt.isNotNull() } }
        OkResponse()
    }

    handle(Api.notificationPreferences) {
        dbQuery { NotificationInbox.preferences(user.userId) }
    }

    handle(Api.saveNotificationPreferences) {
        val req = body
        ensure(req.preferences.map { it.category }.toSet().size == req.preferences.size) { "Her kategori bir kez yazılır" }
        dbQuery {
            req.preferences.forEach { p ->
                if (p.push) {
                    // Açık varsayılandır; satır tutulmaz.
                    NotificationPreferences.deleteWhere { (userId eq user.userId) and (category eq p.category.name) }
                } else {
                    NotificationPreferences.upsert {
                        it[userId] = user.userId
                        it[category] = p.category.name
                        it[push] = false
                    }
                }
            }
            NotificationInbox.preferences(user.userId)
        }
    }
}

private const val DEFAULT_PAGE = 50
private const val MAX_PAGE = 100

private object NotificationInbox {
    fun wiresOf(category: NotificationCategory): List<String> =
        NotificationType.entries.filter { it.category == category }.map { it.wire }

    fun preferences(userId: UUID): List<NotificationPreferenceDto> {
        val muted = NotificationPreferences.selectAll()
            .where { (NotificationPreferences.userId eq userId) and (NotificationPreferences.push eq false) }
            .map { NotificationCategory.valueOf(it[NotificationPreferences.category]) }.toSet()
        return NotificationCategory.entries.map { NotificationPreferenceDto(it, push = it !in muted) }
    }
}
