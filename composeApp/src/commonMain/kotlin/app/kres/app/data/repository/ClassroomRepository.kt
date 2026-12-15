package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.shared.api.Api
import app.kres.shared.model.AttendanceEntryDto
import app.kres.shared.model.AttendanceMark
import app.kres.shared.model.AttendanceSyncOp
import app.kres.shared.model.AttendanceSyncRequest
import app.kres.shared.model.AttendanceSyncResultDto
import app.kres.shared.model.BulkAttendanceRequest
import app.kres.shared.model.BulkDailyReportRequest
import app.kres.shared.model.DailyReportDto
import app.kres.shared.model.HandoverDto
import app.kres.shared.model.MedicationDoseDto
import app.kres.shared.model.ParticipantDto
import app.kres.shared.model.RecordDoseRequest
import app.kres.shared.model.RecordHandoverRequest
import kotlinx.datetime.LocalDate

/** Öğretmen, yönetici ve servis görevlisinin sınıf ekranı: yoklama, yemek, ilaç, teslim. */
interface ClassroomRepository {
    suspend fun participants(groupId: String): List<ParticipantDto>

    suspend fun attendance(groupId: String, date: LocalDate): List<AttendanceEntryDto>
    suspend fun saveAttendance(groupId: String, date: LocalDate, marks: List<AttendanceMark>): List<AttendanceEntryDto>

    /** "Tüm öğrenciler": yetkili olunan bütün sınıfların yoklaması (sunucu süzer; satırlarda groupId dolu). */
    suspend fun allAttendance(date: LocalDate): List<AttendanceEntryDto> = throw UnsupportedOperationException()

    /** Çevrimdışı kuyruktaki yoklamalar (opId ile tekrar güvenli). */
    suspend fun syncAttendance(ops: List<AttendanceSyncOp>): List<AttendanceSyncResultDto> = throw UnsupportedOperationException()

    suspend fun reports(groupId: String, date: LocalDate): List<DailyReportDto>
    suspend fun saveReports(groupId: String, request: BulkDailyReportRequest): List<DailyReportDto>

    suspend fun doses(groupId: String, date: LocalDate): List<MedicationDoseDto>
    suspend fun recordDose(medicationId: String, date: LocalDate, note: String?): MedicationDoseDto

    suspend fun handovers(groupId: String, date: LocalDate): List<HandoverDto>
    suspend fun recordHandover(participantId: String, request: RecordHandoverRequest): HandoverDto
}

class RemoteClassroomRepository(private val api: ApiClient) : ClassroomRepository {
    private fun group(id: String) = mapOf("groupId" to id)

    override suspend fun participants(groupId: String) =
        api.get(Api.groupParticipants, path = group(groupId))

    override suspend fun attendance(groupId: String, date: LocalDate) =
        api.get(Api.groupAttendance, path = group(groupId), query = mapOf("date" to date))

    override suspend fun saveAttendance(groupId: String, date: LocalDate, marks: List<AttendanceMark>) =
        api.send(Api.saveAttendance, BulkAttendanceRequest(date, marks), path = group(groupId))

    override suspend fun allAttendance(date: LocalDate) =
        api.get(Api.allAttendance, query = mapOf("date" to date))

    override suspend fun syncAttendance(ops: List<AttendanceSyncOp>) =
        api.send(Api.syncAttendance, AttendanceSyncRequest(ops))

    override suspend fun reports(groupId: String, date: LocalDate) =
        api.get(Api.groupReports, path = group(groupId), query = mapOf("date" to date))

    override suspend fun saveReports(groupId: String, request: BulkDailyReportRequest) =
        api.send(Api.saveGroupReports, request, path = group(groupId))

    override suspend fun doses(groupId: String, date: LocalDate) =
        api.get(Api.groupDoses, path = group(groupId), query = mapOf("date" to date))

    override suspend fun recordDose(medicationId: String, date: LocalDate, note: String?) =
        api.send(Api.recordDose, RecordDoseRequest(date, note), path = mapOf("medicationId" to medicationId))

    override suspend fun handovers(groupId: String, date: LocalDate) =
        api.get(Api.groupHandovers, path = group(groupId), query = mapOf("date" to date))

    override suspend fun recordHandover(participantId: String, request: RecordHandoverRequest) =
        api.send(Api.recordHandover, request, path = mapOf("participantId" to participantId))
}
