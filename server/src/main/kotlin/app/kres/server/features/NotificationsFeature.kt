package app.kres.server.features

import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import org.jetbrains.exposed.sql.*

/** Uygulama içi bildirim kutusu. Anlık bildirim kaçsa bile her şey burada görünür. */
fun ApiRegistry.notificationsFeature(s: Services) {

    handle(Api.notifications) {
        dbQuery {
            Notifications.selectAll().where { Notifications.userId eq user.userId }
                .orderBy(Notifications.createdAt, SortOrder.DESC).limit(100)
                .map {
                    NotificationDto(
                        id = it[Notifications.id].toString(),
                        type = it[Notifications.type],
                        title = it[Notifications.title],
                        body = it[Notifications.body],
                        createdAt = it[Notifications.createdAt],
                        readAt = it[Notifications.readAt],
                        data = s.notifier.decodeData(it[Notifications.data]),
                    )
                }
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
}
