package app.kres.app.ui.classroom

import app.kres.app.data.network.ApiException
import app.kres.app.data.repository.ClassroomRepository
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.valueOrNull
import app.kres.shared.i18n.AppText
import app.kres.shared.model.AttendanceEntryDto
import app.kres.shared.model.AttendanceMark
import app.kres.shared.model.BulkDailyReportRequest
import app.kres.shared.model.DailyReportDto
import app.kres.shared.model.DailyReportFields
import app.kres.shared.model.HandoverDto
import app.kres.shared.model.MealAmount
import app.kres.shared.model.MedicationDoseDto
import app.kres.shared.model.ParticipantDto
import app.kres.shared.model.ParticipantFieldsOverride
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Yemek ve uyku girişi: "herkese uygula" yalnızca gelenlere, tek çocuk düzeltmesi yalnızca o çocuğa gider. */
@OptIn(ExperimentalCoroutinesApi::class)
class MealsViewModelTest {
    private val day = LocalDate(2026, 12, 14)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private inner class FakeClassroom(private val fail: Boolean = false) : ClassroomRepository {
        val requests = mutableListOf<BulkDailyReportRequest>()
        var reports = listOf(
            DailyReportDto("p1", "Defne", day, DailyReportFields()),
            DailyReportDto("p2", "Can", day, DailyReportFields()),
        )

        override suspend fun reports(groupId: String, date: LocalDate) = reports
        override suspend fun saveReports(groupId: String, request: BulkDailyReportRequest): List<DailyReportDto> {
            if (fail) throw ApiException(400, "validation", "Geçersiz değer")
            requests += request
            reports = reports.map { r ->
                val override = request.overrides.firstOrNull { it.participantId == r.participantId }
                r.copy(fields = override?.fields ?: request.defaults)
            }
            return reports
        }

        override suspend fun participants(groupId: String): List<ParticipantDto> = emptyList()
        override suspend fun attendance(groupId: String, date: LocalDate): List<AttendanceEntryDto> = emptyList()
        override suspend fun saveAttendance(groupId: String, date: LocalDate, marks: List<AttendanceMark>): List<AttendanceEntryDto> = emptyList()
        override suspend fun doses(groupId: String, date: LocalDate): List<MedicationDoseDto> = emptyList()
        override suspend fun recordDose(medicationId: String, date: LocalDate, note: String?): MedicationDoseDto = error("kullanılmıyor")
        override suspend fun handovers(groupId: String, date: LocalDate): List<HandoverDto> = emptyList()
        override suspend fun recordHandover(participantId: String, request: RecordHandoverRequest): HandoverDto = error("kullanılmıyor")
    }

    private val lunchAll = DailyReportFields(lunch = MealAmount.ALL)

    @Test
    fun applyToAllSendsDefaultsOnlyForPresentChildren() = runTest {
        val repo = FakeClassroom()
        val vm = MealsViewModel(repo, "g1", day)

        vm.applyToAll(lunchAll)

        val request = repo.requests.single()
        assertEquals(lunchAll, request.defaults)
        assertTrue(request.onlyPresent)
        assertTrue(request.overrides.isEmpty())
        assertTrue(vm.state.value.reports.valueOrNull!!.all { it.fields == lunchAll })
        assertEquals(AppText.classroomBugunGelenHerkeseUygulandi(), vm.state.value.message)
    }

    @Test
    fun saveChildSendsOnlyThatOverride() = runTest {
        val repo = FakeClassroom()
        val vm = MealsViewModel(repo, "g1", day)

        vm.saveChild("p2", lunchAll)

        assertEquals(listOf(ParticipantFieldsOverride("p2", lunchAll)), repo.requests.single().overrides)
        assertEquals(DailyReportFields(), repo.requests.single().defaults)
        assertEquals(AppText.classroomKaydedildi(), vm.state.value.message)
    }

    @Test
    fun failedSaveKeepsReportsAndShowsError() = runTest {
        val vm = MealsViewModel(FakeClassroom(fail = true), "g1", day)

        vm.applyToAll(lunchAll)

        assertFalse(vm.state.value.saving)
        assertEquals("Geçersiz değer", vm.state.value.message)
        val reports = (vm.state.value.reports as LoadState.Ready).value
        assertTrue(reports.all { it.fields == DailyReportFields() })
    }
}
