package app.kres.app.ui.classroom

import app.kres.app.data.repository.AttendanceSaver
import app.kres.app.data.repository.ClassroomRepository
import app.kres.app.data.repository.MarkState
import app.kres.app.data.storage.InMemoryCacheStore
import kotlinx.coroutines.CoroutineScope
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.valueOrNull
import app.kres.shared.model.AttendanceEntryDto
import app.kres.shared.model.AttendanceMark
import app.kres.shared.model.AttendanceStatus
import app.kres.shared.model.BulkDailyReportRequest
import app.kres.shared.model.DailyReportDto
import app.kres.shared.model.HandoverDto
import app.kres.shared.model.MedicationDoseDto
import app.kres.shared.model.ParticipantDto
import app.kres.shared.model.RecordHandoverRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** ViewModel'ler sahte bir repository ile, sunucu olmadan test edilir. */
@OptIn(ExperimentalCoroutinesApi::class)
class AttendanceViewModelTest {
    private val day = LocalDate(2026, 12, 14)

    private class FakeClassroom(private val day: LocalDate) : ClassroomRepository {
        val entries = mutableListOf(
            entry("p1", "Defne", AttendanceStatus.UNKNOWN),
            entry("p2", "Can", AttendanceStatus.REPORTED_ABSENT),
            entry("p3", "Ela", AttendanceStatus.PRESENT),
        )
        val savedMarks = mutableListOf<AttendanceMark>()

        fun entry(id: String, name: String, status: AttendanceStatus) = AttendanceEntryDto(id, name, day, status)

        override suspend fun attendance(groupId: String, date: LocalDate) = entries.toList()
        override suspend fun saveAttendance(groupId: String, date: LocalDate, marks: List<AttendanceMark>): List<AttendanceEntryDto> {
            savedMarks += marks
            marks.forEach { mark ->
                val index = entries.indexOfFirst { it.participantId == mark.participantId }
                entries[index] = entries[index].copy(status = mark.status)
            }
            return entries.toList()
        }

        override suspend fun participants(groupId: String): List<ParticipantDto> = emptyList()
        override suspend fun reports(groupId: String, date: LocalDate): List<DailyReportDto> = emptyList()
        override suspend fun saveReports(groupId: String, request: BulkDailyReportRequest): List<DailyReportDto> = emptyList()
        override suspend fun doses(groupId: String, date: LocalDate): List<MedicationDoseDto> = emptyList()
        override suspend fun recordDose(medicationId: String, date: LocalDate, note: String?): MedicationDoseDto = error("kullanılmıyor")
        override suspend fun handovers(groupId: String, date: LocalDate): List<HandoverDto> = emptyList()
        override suspend fun recordHandover(participantId: String, request: RecordHandoverRequest): HandoverDto = error("kullanılmıyor")
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher()) // viewModelScope ana iş parçacığını kullanır

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun saver(repo: ClassroomRepository, scope: CoroutineScope) = AttendanceSaver(repo, InMemoryCacheStore(), scope, flushEveryMillis = 0)

    @Test
    fun markRestPresentSavesOnlyUnmarkedChildrenImmediately() = runTest {
        val repo = FakeClassroom(day)
        val vm = AttendanceViewModel(repo, saver(repo, CoroutineScope(UnconfinedTestDispatcher(testScheduler))), "g1", day)
        assertIs<LoadState.Ready<*>>(vm.state.value.entries)

        vm.markRestPresent()

        // Veli "gelmeyecek" dediği çocuğa dokunulmaz, zaten gelmiş olan yeniden gönderilmez; Kaydet beklenmez.
        assertEquals(listOf(AttendanceMark("p1", AttendanceStatus.PRESENT)), repo.savedMarks)
        val p1 = vm.state.value.entries.valueOrNull!!.first { it.participantId == "p1" }
        assertEquals(AttendanceStatus.PRESENT, vm.statusOf(p1))
        assertEquals(MarkState.Saved, vm.rowOf(p1)?.state)
    }

    @Test
    fun tappingTheCurrentStatusSendsNothing() = runTest {
        val repo = FakeClassroom(day)
        val vm = AttendanceViewModel(repo, saver(repo, CoroutineScope(UnconfinedTestDispatcher(testScheduler))), "g1", day)
        val ela = repo.entries.first { it.participantId == "p3" }

        vm.mark(ela, AttendanceStatus.PRESENT)
        assertTrue(repo.savedMarks.isEmpty())

        vm.mark(ela, AttendanceStatus.ABSENT)
        assertEquals(listOf(AttendanceMark("p3", AttendanceStatus.ABSENT)), repo.savedMarks)
    }
}
