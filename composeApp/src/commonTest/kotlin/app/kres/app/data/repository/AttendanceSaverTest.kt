package app.kres.app.data.repository

import app.kres.app.data.network.ApiException
import app.kres.app.data.storage.InMemoryCacheStore
import app.kres.shared.i18n.AppText
import app.kres.shared.model.AttendanceEntryDto
import app.kres.shared.model.AttendanceMark
import app.kres.shared.model.AttendanceStatus
import app.kres.shared.model.AttendanceSyncOp
import app.kres.shared.model.AttendanceSyncResultDto
import app.kres.shared.model.BulkDailyReportRequest
import app.kres.shared.model.DailyReportDto
import app.kres.shared.model.DayLock
import app.kres.shared.model.HandoverDto
import app.kres.shared.model.MedicationDoseDto
import app.kres.shared.model.ParticipantDto
import app.kres.shared.model.RecordHandoverRequest
import app.kres.shared.model.SyncOpStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Kuyruktaki yoklamanın günü geçince sunucu reddeder: işaret düşer, hata görünür, yeniden denenmez. */
@OptIn(ExperimentalCoroutinesApi::class)
class AttendanceSaverTest {
    private val yesterday = LocalDate(2026, 12, 14)

    private class Fake : ClassroomRepository {
        var offline = true
        val synced = mutableListOf<AttendanceSyncOp>()

        override suspend fun saveAttendance(groupId: String, date: LocalDate, marks: List<AttendanceMark>): List<AttendanceEntryDto> =
            if (offline) throw ApiException(0, ApiException.NETWORK, "yok") else emptyList()

        override suspend fun syncAttendance(ops: List<AttendanceSyncOp>): List<AttendanceSyncResultDto> {
            synced += ops
            return ops.map { AttendanceSyncResultDto(it.opId, SyncOpStatus.REJECTED, error = "Geçmiş günler değiştirilemez", errorCode = DayLock.PAST_DAY_LOCKED) }
        }

        override suspend fun participants(groupId: String): List<ParticipantDto> = emptyList()
        override suspend fun attendance(groupId: String, date: LocalDate): List<AttendanceEntryDto> = emptyList()
        override suspend fun reports(groupId: String, date: LocalDate): List<DailyReportDto> = emptyList()
        override suspend fun saveReports(groupId: String, request: BulkDailyReportRequest): List<DailyReportDto> = emptyList()
        override suspend fun doses(groupId: String, date: LocalDate): List<MedicationDoseDto> = emptyList()
        override suspend fun recordDose(medicationId: String, date: LocalDate, note: String?): MedicationDoseDto = error("yok")
        override suspend fun handovers(groupId: String, date: LocalDate): List<HandoverDto> = emptyList()
        override suspend fun recordHandover(participantId: String, request: RecordHandoverRequest): HandoverDto = error("yok")
    }

    @Test
    fun queuedMarkRejectedAfterMidnightIsDroppedWithNotice() = runTest {
        val repo = Fake()
        val store = InMemoryCacheStore()
        val saver = AttendanceSaver(repo, store, CoroutineScope(UnconfinedTestDispatcher(testScheduler)), now = { Instant.parse("2026-12-14T20:50:00Z") }, flushEveryMillis = 0)
        val notices = mutableListOf<String>()
        val collector = CoroutineScope(UnconfinedTestDispatcher(testScheduler)).also { s -> s.launchCollect(saver, notices) }
        val key = MarkKey("g1", yesterday, "p1")

        saver.submit(key, AttendanceStatus.PRESENT)
        assertEquals(MarkState.Queued, saver.marks.value.getValue(key).state)
        assertTrue(store.read(AttendanceSaver.STORE_KEY)!!.contains("p1"))

        // Gece yarısı geçti, bağlantı geldi.
        repo.offline = false
        saver.flush()
        val state = saver.marks.value.getValue(key).state
        assertEquals(MarkState.Failed(AppText.classroomGecmisGunlerDegistirilemez(), retryable = false), state)
        assertNull(store.read(AttendanceSaver.STORE_KEY), "Reddedilen işaret kuyruktan düşer")
        assertEquals(listOf(AppText.classroomGecmisGunlerDegistirilemez()), notices)

        // Yeniden denenmez: bir sonraki eşitlemede gönderilecek bir şey yok.
        saver.flush()
        assertEquals(1, repo.synced.size)
        collector.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    @Test
    fun queueSurvivesRestart() = runTest {
        val store = InMemoryCacheStore()
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val first = AttendanceSaver(Fake(), store, scope, flushEveryMillis = 0)
        val key = MarkKey("g1", yesterday, "p2")
        first.submit(key, AttendanceStatus.ABSENT)

        val second = AttendanceSaver(Fake(), store, scope, flushEveryMillis = 0)
        assertEquals(RowMark(AttendanceStatus.ABSENT, MarkState.Queued), second.marks.value[key])
    }

    private fun CoroutineScope.launchCollect(saver: AttendanceSaver, into: MutableList<String>) {
        launch { saver.notices.collect { into += it } }
    }
}
