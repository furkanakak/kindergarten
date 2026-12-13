package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.shared.api.Api
import app.kres.shared.model.MarkNotificationsReadRequest
import app.kres.shared.model.NotificationDto

/** Uygulama içi bildirimler (anlık bildirimlerin uygulama içindeki kopyası). */
interface NotificationsRepository {
    suspend fun list(): List<NotificationDto>
    suspend fun markRead(ids: List<String>)
    suspend fun markAllRead()
}

class RemoteNotificationsRepository(private val api: ApiClient) : NotificationsRepository {
    override suspend fun list() = api.get(Api.notifications)

    override suspend fun markRead(ids: List<String>) {
        api.send(Api.markNotificationsRead, MarkNotificationsReadRequest(ids = ids))
    }

    override suspend fun markAllRead() {
        api.send(Api.markNotificationsRead, MarkNotificationsReadRequest(all = true))
    }
}
