package app.kres.app.ui.health

import app.kres.app.data.repository.ChildRepository
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.valueOrNull
import app.kres.shared.model.AttendanceEntryDto
import app.kres.shared.model.ChildTodayDto
import app.kres.shared.model.CreateMedicationRequest
import app.kres.shared.model.FeeChargeDto
import app.kres.shared.model.MedicationDto
import app.kres.shared.model.SaveVaccinationRequest
import app.kres.shared.model.VaccinationDto
import app.kres.shared.model.VaccinationStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Aşı kartı: liste ekrandayken yenileme (kayıt, silme) listeyi yükleme göstergesine çevirip titretmez. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChildVaccinationsViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun vaccination(id: String, child: String = "c1") = VaccinationDto(
        id = id,
        participantId = child,
        vaccine = "KKK",
        administeredOn = LocalDate(2026, 3, 1),
        status = VaccinationStatus.DONE,
        recordedByName = "Ayşe",
        updatedAt = Instant.fromEpochMilliseconds(0),
    )

    private inner class FakeChildren : ChildRepository {
        val lists = mutableMapOf("c1" to listOf(vaccination("v1"), vaccination("v2")), "c2" to listOf(vaccination("v3", "c2")))
        var loads = 0

        override suspend fun vaccinations(participantId: String): List<VaccinationDto> {
            loads++
            return lists.getValue(participantId)
        }

        override suspend fun deleteVaccination(vaccinationId: String) {
            lists["c1"] = lists.getValue("c1").filterNot { it.id == vaccinationId }
        }

        override suspend fun createVaccination(participantId: String, request: SaveVaccinationRequest): VaccinationDto {
            val created = vaccination("v9", participantId).copy(vaccine = request.vaccine)
            lists[participantId] = lists.getValue(participantId) + created
            return created
        }

        override suspend fun updateVaccination(vaccinationId: String, request: SaveVaccinationRequest) = error("kullanılmıyor")
        override suspend fun today(participantId: String, date: LocalDate): ChildTodayDto = error("kullanılmıyor")
        override suspend fun reportAbsence(participantId: String, date: LocalDate, reason: String?): AttendanceEntryDto = error("kullanılmıyor")
        override suspend fun medications(participantId: String): List<MedicationDto> = emptyList()
        override suspend fun createMedication(participantId: String, request: CreateMedicationRequest): MedicationDto = error("kullanılmıyor")
        override suspend fun cancelMedication(medicationId: String, reason: String): MedicationDto = error("kullanılmıyor")
        override suspend fun fees(participantId: String): List<FeeChargeDto> = emptyList()
    }

    @Test
    fun deletingKeepsTheListOnScreenInsteadOfShowingTheLoader() = runTest {
        val repo = FakeChildren()
        val vm = ChildVaccinationsViewModel(repo, "c1")
        assertEquals(2, vm.state.value.vaccinations.valueOrNull?.size)

        val seen = mutableListOf<LoadState<List<VaccinationDto>>>()
        val job = vm.state.onEach { seen += it.vaccinations }.launchIn(backgroundScope)
        vm.delete(vm.state.value.vaccinations.valueOrNull!!.first())

        assertFalse(seen.any { it is LoadState.Loading }, "liste yenilenirken yükleme göstergesine geçmemeli: $seen")
        assertEquals(listOf("v2"), vm.state.value.vaccinations.valueOrNull?.map { it.id })
        job.cancel()
    }

    @Test
    fun selectingTheSameChildDoesNotReload() = runTest {
        val repo = FakeChildren()
        val vm = ChildVaccinationsViewModel(repo, "c1")
        vm.selectChild("c1")
        assertEquals(1, repo.loads)
    }

    @Test
    fun selectingAnotherChildLoadsItsList() = runTest {
        val repo = FakeChildren()
        val vm = ChildVaccinationsViewModel(repo, "c1")
        vm.selectChild("c2")
        assertEquals(listOf("v3"), vm.state.value.vaccinations.valueOrNull?.map { it.id })
        assertTrue(repo.loads == 2)
    }
}
