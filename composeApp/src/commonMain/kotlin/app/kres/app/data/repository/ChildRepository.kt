package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.shared.api.Api
import app.kres.shared.model.AttendanceEntryDto
import app.kres.shared.model.ChildTodayDto
import app.kres.shared.model.CancelRecordRequest
import app.kres.shared.model.CreateMedicationRequest
import app.kres.shared.model.FeeChargeDto
import app.kres.shared.model.MedicationDto
import app.kres.shared.model.ReportAbsenceRequest
import app.kres.shared.model.SaveVaccinationRequest
import app.kres.shared.model.VaccinationDto
import kotlinx.datetime.LocalDate

/** Velinin kendi çocuğuyla ilgili ekranları: günün özeti, devamsızlık bildirimi, ilaç talimatı, aşı kartı, aidat. */
interface ChildRepository {
    /** Yoklama, yemek, teslim, ilaç, menü ve son fotoğraflar tek istekte. Kapalı modüllerin alanları boş gelir. */
    suspend fun today(participantId: String, date: LocalDate): ChildTodayDto
    suspend fun reportAbsence(participantId: String, date: LocalDate, reason: String?): AttendanceEntryDto
    suspend fun medications(participantId: String): List<MedicationDto>
    suspend fun createMedication(participantId: String, request: CreateMedicationRequest): MedicationDto

    /** Talimat silinmez, gerekçeyle iptal edilir; verilmiş dozlarla birlikte geçmişte kalır. */
    suspend fun cancelMedication(medicationId: String, reason: String): MedicationDto
    suspend fun vaccinations(participantId: String): List<VaccinationDto>
    suspend fun createVaccination(participantId: String, request: SaveVaccinationRequest): VaccinationDto
    suspend fun updateVaccination(vaccinationId: String, request: SaveVaccinationRequest): VaccinationDto
    suspend fun deleteVaccination(vaccinationId: String)
    suspend fun fees(participantId: String): List<FeeChargeDto>
}

class RemoteChildRepository(private val api: ApiClient) : ChildRepository {
    private fun child(id: String) = mapOf("participantId" to id)

    override suspend fun today(participantId: String, date: LocalDate) =
        api.get(Api.childToday, path = child(participantId), query = mapOf("date" to date))

    override suspend fun reportAbsence(participantId: String, date: LocalDate, reason: String?) =
        api.send(Api.reportAbsence, ReportAbsenceRequest(date, reason), path = child(participantId))

    override suspend fun medications(participantId: String) =
        api.get(Api.participantMedications, path = child(participantId))

    override suspend fun createMedication(participantId: String, request: CreateMedicationRequest) =
        api.send(Api.createMedication, request, path = child(participantId))

    override suspend fun cancelMedication(medicationId: String, reason: String) =
        api.send(Api.cancelMedication, CancelRecordRequest(reason), path = mapOf("medicationId" to medicationId))

    override suspend fun vaccinations(participantId: String) =
        api.get(Api.participantVaccinations, path = child(participantId))

    override suspend fun createVaccination(participantId: String, request: SaveVaccinationRequest) =
        api.send(Api.createVaccination, request, path = child(participantId))

    override suspend fun updateVaccination(vaccinationId: String, request: SaveVaccinationRequest) =
        api.send(Api.updateVaccination, request, path = mapOf("vaccinationId" to vaccinationId))

    override suspend fun deleteVaccination(vaccinationId: String) {
        api.delete(Api.deleteVaccination, path = mapOf("vaccinationId" to vaccinationId))
    }

    override suspend fun fees(participantId: String) =
        api.get(Api.participantFees, path = child(participantId))
}
