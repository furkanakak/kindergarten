package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.shared.api.Api
import app.kres.shared.model.LessonPlanWeekDto
import app.kres.shared.model.LessonWeekRequest
import app.kres.shared.model.SaveLessonEntryRequest
import kotlinx.datetime.LocalDate

/** Sınıfın haftalık ders programı. */
interface LessonPlanRepository {
    /** [week] haftanın herhangi bir günü; null ise kurumun bu haftası. */
    suspend fun week(groupId: String, week: LocalDate?): LessonPlanWeekDto
    suspend fun add(groupId: String, request: SaveLessonEntryRequest): LessonPlanWeekDto
    suspend fun update(entryId: String, request: SaveLessonEntryRequest): LessonPlanWeekDto
    suspend fun delete(entryId: String)
    suspend fun copyPrevious(groupId: String, weekStart: LocalDate): LessonPlanWeekDto
    suspend fun publish(groupId: String, weekStart: LocalDate): LessonPlanWeekDto
}

class RemoteLessonPlanRepository(private val api: ApiClient) : LessonPlanRepository {
    override suspend fun week(groupId: String, week: LocalDate?) =
        api.get(Api.lessonPlan, path = mapOf("groupId" to groupId), query = mapOf("week" to week))

    override suspend fun add(groupId: String, request: SaveLessonEntryRequest) =
        api.send(Api.addLessonEntry, request, path = mapOf("groupId" to groupId))

    override suspend fun update(entryId: String, request: SaveLessonEntryRequest) =
        api.send(Api.updateLessonEntry, request, path = mapOf("entryId" to entryId))

    override suspend fun delete(entryId: String) {
        api.delete(Api.deleteLessonEntry, path = mapOf("entryId" to entryId))
    }

    override suspend fun copyPrevious(groupId: String, weekStart: LocalDate) =
        api.send(Api.copyLessonWeek, LessonWeekRequest(weekStart), path = mapOf("groupId" to groupId))

    override suspend fun publish(groupId: String, weekStart: LocalDate) =
        api.send(Api.publishLessonWeek, LessonWeekRequest(weekStart), path = mapOf("groupId" to groupId))
}
