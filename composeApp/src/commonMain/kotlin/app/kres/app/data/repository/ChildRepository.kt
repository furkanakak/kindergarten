package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.shared.api.Api
import app.kres.shared.model.AttendanceEntryDto
import app.kres.shared.model.ChildTodayDto
import app.kres.shared.model.CreateMedicationRequest
import app.kres.shared.model.FeeChargeDto
import app.kres.shared.model.MedicationDto
import app.kres.shared.model.ReportAbsenceRequest
import kotlinx.datetime.LocalDate

/** Velinin kendi çocuğuyla ilgili ekranları: günün özeti, devamsızlık bildirimi, ilaç talimatı, aidat. */
interface ChildRepository {
    /** Yoklama, yemek, teslim, ilaç, menü ve son fotoğraflar tek istekte. Kapalı modüllerin alanları boş gelir. */
    suspend fun today(participantId: String, date: LocalDate): ChildTodayDto
    suspend fun reportAbsence(participantId: String, date: LocalDate, reason: String?): AttendanceEntryDto
    suspend fun medications(participantId: String): List<MedicationDto>
    suspend fun createMedication(participantId: String, request: CreateMedicationRequest): MedicationDto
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

    override suspend fun fees(participantId: String) =
        api.get(Api.participantFees, path = child(participantId))
}
